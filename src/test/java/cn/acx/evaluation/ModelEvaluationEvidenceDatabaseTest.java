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
}
