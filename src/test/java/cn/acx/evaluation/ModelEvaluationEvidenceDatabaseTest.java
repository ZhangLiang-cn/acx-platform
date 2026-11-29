package cn.acx.evaluation;

import cn.acx.model.ModelGateway;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@EnabledIfEnvironmentVariable(named="ACX_TEST_DB_URL",matches=".+")
class ModelEvaluationEvidenceDatabaseTest {
    @Test void batchesOnlyRecentMatchingModelRunsAndPreservesEmptyProfiles(){
        var ds=new DriverManagerDataSource(System.getenv("ACX_TEST_DB_URL"),System.getenv("ACX_TEST_DB_USER"),System.getenv("ACX_TEST_DB_PASSWORD"));
        new ResourceDatabasePopulator(new ClassPathResource("schema.sql")).execute(ds);
        var jdbc=new JdbcTemplate(ds);
        var gateway=mock(ModelGateway.class);
        String a="test-"+UUID.randomUUID(),b="test-"+UUID.randomUUID(),empty="test-"+UUID.randomUUID();
        var real=new ModelGateway("","","","http://127.0.0.1:11434/v1","fixture","");
        Object identity=real.configurationIdentity("local");
        String fingerprint=ModelGateway.evaluationFingerprint(identity);
        assertNotNull(fingerprint);
        when(gateway.configurationIdentity(a)).thenReturn(identity);
        when(gateway.configurationIdentity(b)).thenReturn(identity);
        when(gateway.configurationIdentity(empty)).thenReturn(identity);
        when(gateway.list()).thenReturn(List.of(
            new ModelGateway.ModelView(a,"current","LOCAL","CONFIGURED"),
            new ModelGateway.ModelView(b,"current","CLOUD","CONFIGURED"),
            new ModelGateway.ModelView(empty,"empty","LOCAL","CONFIGURED")));
        try {
            insert(jdbc,a,"current",0,true,fingerprint,EvaluationService.PROTOCOL_VERSION,512);
            insert(jdbc,a,"current",31,true,fingerprint,EvaluationService.PROTOCOL_VERSION,512);
            insert(jdbc,a,"current",-1,true,fingerprint,EvaluationService.PROTOCOL_VERSION,512);
            insert(jdbc,a,"retired",0,true,fingerprint,EvaluationService.PROTOCOL_VERSION,512);
            insert(jdbc,b,"current",0,false,fingerprint,EvaluationService.PROTOCOL_VERSION,512);
            insert(jdbc,a,"current",0,true,null,null,512);
            insert(jdbc,a,"current",0,true,"f".repeat(64),EvaluationService.PROTOCOL_VERSION,512);
            insert(jdbc,a,"current",0,true,fingerprint,"old-protocol",512);
            insert(jdbc,a,"current",0,true,fingerprint,EvaluationService.PROTOCOL_VERSION,128);
            var profiles=new ModelEvaluationEvidence(jdbc,gateway).profiles();
            assertEquals(3,profiles.size());
            assertEquals(1,profiles.get(0).direct().valid());
            assertEquals(1,profiles.get(0).direct().passed());
            assertEquals(1,profiles.get(1).direct().valid());
            assertEquals(0,profiles.get(1).direct().passed());
            assertEquals(0,profiles.get(2).direct().total());
            assertNull(profiles.get(2).direct().passRate());
            assertEquals(0,profiles.get(0).enhanced().total());
            assertEquals(1,profiles.get(0).paired().runs());
            assertEquals(0,profiles.get(0).paired().validPairs());
            assertEquals(1,profiles.get(0).paired().excluded());
            assertEquals(0,profiles.get(2).paired().runs());
            UUID run=jdbc.queryForObject("SELECT id FROM acx_eval_runs WHERE model_id=? AND model_name=? AND config_fingerprint=? AND protocol_version=? AND max_output_tokens=512 AND created_at<=now() AND created_at>now()-interval '1 day'",UUID.class,a,"current",fingerprint,EvaluationService.PROTOCOL_VERSION);
            jdbc.update("INSERT INTO acx_eval_results(run_id,mode,output,passed,calls,tokens,latency_ms,outcome) VALUES (?,'ACX','answer',true,1,10,5,'PASSED'),(?,'RETRY_CONTROL','wrong',false,2,20,5,'ANSWER_MISMATCH')",run,run);
            var paired=new ModelEvaluationEvidence(jdbc,gateway).profiles().getFirst().paired();
            assertEquals(1,paired.validPairs());assertEquals(1,paired.enhancedOnly());assertEquals(1.0,paired.accuracyDelta());assertEquals(0,paired.equalCallPairs());assertNull(paired.equalCallAccuracyDelta());assertEquals(10.0,paired.enhancedTokensPerSuccess());assertNull(paired.controlTokensPerSuccess());
        } finally {
            jdbc.update("DELETE FROM acx_eval_runs WHERE model_id IN (?,?)",a,b);
        }
    }
    private void insert(JdbcTemplate jdbc,String model,String name,int age,boolean passed,String fingerprint,String protocol,int budget){
        UUID id=UUID.randomUUID();
        jdbc.update("INSERT INTO acx_eval_runs(id,model_id,model_name,question,expected,max_output_tokens,config_fingerprint,protocol_version,created_at) VALUES (?,?,?,?,?,?,?,?,now()-(? * interval '1 day'))",
            id,model,name,"fixture","answer",budget,fingerprint,protocol,age);
        jdbc.update("INSERT INTO acx_eval_results(run_id,mode,output,passed,calls,tokens,latency_ms,outcome) VALUES (?,'DIRECT',?,?,1,10,5,?)",
            id,passed?"answer":"wrong",passed,passed?"PASSED":"ANSWER_MISMATCH");
    }

    @Test void equalBudgetArchivePreservesIndependentProtocolAndUnknownUsage(){
        var ds=new DriverManagerDataSource(System.getenv("ACX_TEST_DB_URL"),System.getenv("ACX_TEST_DB_USER"),System.getenv("ACX_TEST_DB_PASSWORD"));
        new ResourceDatabasePopulator(new ClassPathResource("schema.sql")).execute(ds);
        var jdbc=new JdbcTemplate(ds);
        var archive=new EqualBudgetArchive(jdbc);
        var req=new EqualBudgetExperiment.Request("fixture","Unicode 题目","答案",128,true);
        var stage=new EqualBudgetExperiment.Stage("答案","PASSED",true,null,null,5,null);
        var report=new EqualBudgetExperiment.Report(EqualBudgetExperiment.PROTOCOL,"fixture","a".repeat(64),64,64,128,192,3,stage,stage,stage,null,null,null,"COMPARABLE");
        var saved=archive.save(req,report);
        try{
            var loaded=new EqualBudgetArchive(jdbc).get(saved.id());
            assertEquals(req.question(),loaded.question());assertEquals(req.expected(),loaded.expected());assertEquals(report,loaded.report());
            assertTrue(archive.list(0).stream().anyMatch(row->row.id().equals(saved.id())&&row.protocol().equals(EqualBudgetExperiment.PROTOCOL)));
            assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM acx_eval_runs WHERE id=?",Integer.class,saved.id()));
            assertThrows(org.springframework.web.server.ResponseStatusException.class,()->archive.list(-1));
        }finally{archive.delete(saved.id());}
        assertThrows(org.springframework.web.server.ResponseStatusException.class,()->archive.get(saved.id()));
    }

    @Test void budgetTrialArchiveScopesEvidenceAndPreservesConflictsAndUnknownUsage(){
        var ds=new DriverManagerDataSource(System.getenv("ACX_TEST_DB_URL"),System.getenv("ACX_TEST_DB_USER"),System.getenv("ACX_TEST_DB_PASSWORD"));
        new ResourceDatabasePopulator(new ClassPathResource("schema.sql")).execute(ds);
        var jdbc=new JdbcTemplate(ds);
        var policies=new cn.acx.cognitive.BudgetPolicyService(jdbc);
        var tx=new org.springframework.transaction.support.TransactionTemplate(new org.springframework.jdbc.datasource.DataSourceTransactionManager(ds));
        var policy=tx.execute(s->policies.create(new cn.acx.cognitive.BudgetPolicyService.Create("archive fixture",64,128,256)));
        var archive=new BudgetTrialArchive(jdbc);
        var a=new EqualBudgetExperiment.Stage("a","PASSED",true,20L,5L,10,null);
        var b=new EqualBudgetExperiment.Stage("a","PASSED",true,10L,5L,8,null);
        var report=new BudgetPolicyExperiment.Report(BudgetPolicyExperiment.PROTOCOL,"fixture","a".repeat(64),policy,cn.acx.cognitive.TaskComplexity.assess("q",0,0,false),512,64,"BASELINE_FIRST",2,a,b,30L,-10L,"OBSERVED_PAIR");
        try{
            var first=archive.save(new BudgetPolicyExperiment.Request(policy.id(),"fixture","q","a",true),report);
            assertEquals(first,archive.get(first.id()));
            assertEquals(1,archive.list(policy.id(),0).size());
            var single=archive.evidence(policy.id(),"fixture","a".repeat(64));
            assertEquals(1,single.observedPairs());assertEquals(-10.0,single.meanTokenDelta());assertEquals(1,single.distinctQuestions());
            assertEquals(0,archive.evidence(policy.id(),"fixture","b".repeat(64)).attempts());
            var conflicting=archive.save(new BudgetPolicyExperiment.Request(policy.id(),"fixture","q","different",true),report);
            var excluded=archive.evidence(policy.id(),"fixture","a".repeat(64));
            assertEquals(2,excluded.inconclusive());assertEquals(1,excluded.conflictingQuestions());assertNull(excluded.accuracyDelta());
            archive.delete(conflicting.id());archive.delete(first.id());
            assertThrows(org.springframework.web.server.ResponseStatusException.class,()->archive.get(first.id()));
        }finally{
            jdbc.update("DELETE FROM acx_budget_trial_runs WHERE policy_id=?",policy.id());
            jdbc.update("DELETE FROM acx_budget_policies WHERE id=?",policy.id());
        }
    }
}
