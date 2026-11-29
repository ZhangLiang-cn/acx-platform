package cn.acx.evaluation;

import cn.acx.model.ModelGateway;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@EnabledIfEnvironmentVariable(named="ACX_TEST_DB_URL",matches=".+")
class EvaluationBatchDatabaseTest {
    static JdbcTemplate jdbc;
    static TransactionTemplate tx;
    @BeforeAll static void setup(){
        var ds=new DriverManagerDataSource(System.getenv("ACX_TEST_DB_URL"),System.getenv("ACX_TEST_DB_USER"),System.getenv("ACX_TEST_DB_PASSWORD"));
        new ResourceDatabasePopulator(new ClassPathResource("schema.sql")).execute(ds);
        jdbc=new JdbcTemplate(ds);
        tx=new TransactionTemplate(new DataSourceTransactionManager(ds));
    }
    private EvaluationBatchService service(){
        var model=mock(ModelGateway.class);
        when(model.modelName("fixture")).thenReturn("test-model");
        return new EvaluationBatchService(jdbc,model,tx);
    }
    private UUID create(EvaluationBatchService s){
        return s.create(new EvaluationBatchService.Create("cancel fixture","fixture",128,List.of(new EvaluationBatchService.Item("1+1","2"),new EvaluationBatchService.Item("2+2","4"))));
    }
    private String state(UUID id){
        return jdbc.queryForObject("SELECT state FROM acx_eval_batches WHERE id=?",String.class,id);
    }
    @Test void globalDispatchPausePreservesCheckpointsAndExpiresClaims(){
        var s=service();var id=create(s);
        var gate=new EvaluationDispatchGate(jdbc,tx);
        var before=gate.state();
        try{
            s.start(id);var first=s.claim();assertNotNull(first);assertEquals(id,first.batchId());
            var paused=gate.change(new cn.acx.security.VersionedPausePolicy.Change(true,before.revision(),true,"maintenance"));
            s.finish(first,null,null);
            assertEquals("READY",state(id));
            assertNull(service().claim());
            assertEquals("DONE",jdbc.queryForObject("SELECT state FROM acx_eval_batch_items WHERE batch_id=? AND item_no=1",String.class,id));
            assertEquals(paused,new EvaluationDispatchGate(jdbc,tx).state());
            assertThrows(ResponseStatusException.class,()->gate.change(new cn.acx.security.VersionedPausePolicy.Change(false,before.revision(),true,"stale")));
            var resumed=gate.change(new cn.acx.security.VersionedPausePolicy.Change(false,paused.revision(),true,"resume"));
            var second=s.claim();assertNotNull(second);assertEquals(2,second.itemNo());
            gate.change(new cn.acx.security.VersionedPausePolicy.Change(true,resumed.revision(),true,"second pause"));
            jdbc.update("UPDATE acx_eval_batch_items SET lease_until=now()-interval '1 second' WHERE batch_id=?",id);
            assertNull(s.claim());assertEquals("FAILED",state(id));
            assertEquals(3,gate.history().stream().filter(e->e.revision()>before.revision()).count());
        }finally{
            jdbc.update("DELETE FROM acx_eval_batches WHERE id=?",id);
            jdbc.update("DELETE FROM acx_eval_dispatch_events WHERE revision>?",before.revision());
            jdbc.update("UPDATE acx_eval_dispatch_policy SET paused=?,revision=? WHERE singleton=1",before.paused(),before.revision());
        }
    }
    @Test void cancelledDraftCannotStart(){
        var s=service();var id=create(s);
        try{
            s.cancel(id);
            assertEquals("CANCELLED",state(id));
            assertThrows(ResponseStatusException.class,()->s.start(id));
            assertThrows(ResponseStatusException.class,()->s.cancel(id));
            assertEquals(2,jdbc.queryForObject("SELECT count(*) FROM acx_eval_batch_items WHERE batch_id=? AND state='PENDING'",Integer.class,id));
        }finally{jdbc.update("DELETE FROM acx_eval_batches WHERE id=?",id);}
    }
    @Test void pauseThenCancelPreservesCompletedCheckpoint(){
        var s=service();var id=create(s);
        try{
            s.start(id);var claim=s.claim();
            assertNotNull(claim);assertEquals(id,claim.batchId());
            s.pause(id);
            assertThrows(ResponseStatusException.class,()->s.cancel(id));
            s.finish(claim,null,null);
            assertEquals("PAUSED",state(id));
            s.cancel(id);
            assertEquals("CANCELLED",state(id));
            assertEquals("DONE",jdbc.queryForObject("SELECT state FROM acx_eval_batch_items WHERE batch_id=? AND item_no=1",String.class,id));
            assertEquals("PENDING",jdbc.queryForObject("SELECT state FROM acx_eval_batch_items WHERE batch_id=? AND item_no=2",String.class,id));
        }finally{jdbc.update("DELETE FROM acx_eval_batches WHERE id=?",id);}
    }
    @Test void expiredClaimFailsWithoutReschedulingAfterReconstruction(){
        var s=service();var id=create(s);
        try{
            s.start(id);var claim=s.claim();
            assertNotNull(claim);assertEquals(id,claim.batchId());
            jdbc.update("UPDATE acx_eval_batch_items SET lease_until=now()-interval '1 second' WHERE batch_id=?",id);
            var restored=service();
            assertNull(restored.claim());
            assertEquals("FAILED",state(id));
            restored.finish(claim,null,null);
            assertEquals("FAILED",state(id));
            assertEquals("FAILED",jdbc.queryForObject("SELECT state FROM acx_eval_batch_items WHERE batch_id=? AND item_no=1",String.class,id));
            assertEquals("PENDING",jdbc.queryForObject("SELECT state FROM acx_eval_batch_items WHERE batch_id=? AND item_no=2",String.class,id));
            assertThrows(ResponseStatusException.class,()->restored.start(id));
        }finally{jdbc.update("DELETE FROM acx_eval_batches WHERE id=?",id);}
    }
    @Test void lateCompletionCannotCommitExpiredClaim(){
        var s=service();var id=create(s);
        try{
            s.start(id);var claim=s.claim();
            assertNotNull(claim);assertEquals(id,claim.batchId());
            jdbc.update("UPDATE acx_eval_batch_items SET lease_until=now()-interval '1 second' WHERE batch_id=?",id);
            s.finish(claim,null,null);
            assertEquals("FAILED",state(id));
            assertEquals("FAILED",jdbc.queryForObject("SELECT state FROM acx_eval_batch_items WHERE batch_id=? AND item_no=1",String.class,id));
        }finally{jdbc.update("DELETE FROM acx_eval_batches WHERE id=?",id);}
    }

    @Test void recoveryProcessesOnlyRemainingItemsAndRetainsFailure(){
        var s=service();var id=create(s);
        try{
            s.start(id);var first=s.claim();
            assertNotNull(first);assertEquals(id,first.batchId());
            s.finish(first,null,"provider result unknown");
            assertEquals("FAILED",state(id));
            s.resumeRemaining(id);
            assertEquals("READY",state(id));
            var next=s.claim();
            assertNotNull(next);assertEquals(id,next.batchId());assertEquals(2,next.itemNo());
            s.finish(next,null,null);
            assertEquals("FAILED",state(id));
            assertEquals("FAILED",jdbc.queryForObject("SELECT state FROM acx_eval_batch_items WHERE batch_id=? AND item_no=1",String.class,id));
            assertEquals("DONE",jdbc.queryForObject("SELECT state FROM acx_eval_batch_items WHERE batch_id=? AND item_no=2",String.class,id));
            assertThrows(ResponseStatusException.class,()->s.resumeRemaining(id));
        }finally{jdbc.update("DELETE FROM acx_eval_batches WHERE id=?",id);}
    }

    @Test void batchSummarySeparatesProcessedAndPendingItems(){
        var s=service();var id=create(s);
        try{
            s.start(id);var first=s.claim();
            assertNotNull(first);assertEquals(id,first.batchId());
            s.finish(first,null,"provider failure");
            var summary=s.list().stream().filter(b->id.equals(b.get("id"))).findFirst().orElseThrow();
            assertEquals(2,((Number)summary.get("item_count")).intValue());
            assertEquals(0,((Number)summary.get("completed_count")).intValue());
            assertEquals(1,((Number)summary.get("failed_count")).intValue());
            assertEquals(1,((Number)summary.get("pending_count")).intValue());
            assertEquals(0,((Number)summary.get("running_count")).intValue());
            s.resumeRemaining(id);
            var next=s.claim();assertNotNull(next);assertEquals(id,next.batchId());
            s.finish(next,null,null);
            summary=s.list().stream().filter(b->id.equals(b.get("id"))).findFirst().orElseThrow();
            assertEquals(1,((Number)summary.get("completed_count")).intValue());
            assertEquals(1,((Number)summary.get("failed_count")).intValue());
            assertEquals(0,((Number)summary.get("pending_count")).intValue());
        }finally{jdbc.update("DELETE FROM acx_eval_batches WHERE id=?",id);}
    }

    @Test void recoveryMetadataChangesOnlyForAcceptedRecovery(){
        var s=service();var id=create(s);
        try{
            assertEquals(0,jdbc.queryForObject("SELECT recovery_count FROM acx_eval_batches WHERE id=?",Integer.class,id));
            assertNull(jdbc.queryForObject("SELECT last_recovered_at FROM acx_eval_batches WHERE id=?",java.time.OffsetDateTime.class,id));
            assertThrows(ResponseStatusException.class,()->s.resumeRemaining(id));
            s.start(id);var first=s.claim();
            assertNotNull(first);assertEquals(id,first.batchId());
            s.finish(first,null,"provider failure");
            s.resumeRemaining(id);
            assertEquals(1,jdbc.queryForObject("SELECT recovery_count FROM acx_eval_batches WHERE id=?",Integer.class,id));
            var recovered=jdbc.queryForObject("SELECT last_recovered_at FROM acx_eval_batches WHERE id=?",java.time.OffsetDateTime.class,id);
            assertNotNull(recovered);
            assertThrows(ResponseStatusException.class,()->s.resumeRemaining(id));
            assertEquals(1,jdbc.queryForObject("SELECT recovery_count FROM acx_eval_batches WHERE id=?",Integer.class,id));
            assertEquals(recovered,jdbc.queryForObject("SELECT last_recovered_at FROM acx_eval_batches WHERE id=?",java.time.OffsetDateTime.class,id));
            assertEquals(1,((Number)((java.util.Map<?,?>)s.detail(id).get("batch")).get("recovery_count")).intValue());
            var events=(List<?>)s.detail(id).get("recoveries");
            assertEquals(1,events.size());
            var event=(java.util.Map<?,?>)events.getFirst();
            assertEquals(1,((Number)event.get("recovery_no")).intValue());
            assertEquals(1,((Number)event.get("pending_count")).intValue());
            assertEquals(1,((Number)event.get("failed_count")).intValue());
            assertEquals(recovered,jdbc.queryForObject("SELECT recovered_at FROM acx_eval_batch_recoveries WHERE batch_id=? AND recovery_no=1",java.time.OffsetDateTime.class,id));

        }finally{jdbc.update("DELETE FROM acx_eval_batches WHERE id=?",id);}
    }

    @Test void datasetCreatesPinnedRepeatedDraftsAndRejectsCrossSplitDuplicates(){
        var gateway=mock(ModelGateway.class);
        var real=new ModelGateway("","","","http://127.0.0.1:11434/v1","fixture","");
        when(gateway.modelName("fixture")).thenReturn("test-model");
        when(gateway.configurationIdentity("fixture")).thenReturn(real.configurationIdentity("local"));
        var datasets=new EvaluationDatasetService(jdbc,tx,new EvaluationBatchService(jdbc,gateway,tx));
        var dev=new EvaluationDatasetService.Item("DEV","1+1","2");
        var holdout=new EvaluationDatasetService.Item("HOLDOUT","2+2","4");
        assertThrows(ResponseStatusException.class,()->datasets.create(new EvaluationDatasetService.Create("duplicate",List.of(dev,new EvaluationDatasetService.Item("HOLDOUT"," 1+1 ","2")))));
        assertThrows(ResponseStatusException.class,()->datasets.create(new EvaluationDatasetService.Create("invalid",List.of(new EvaluationDatasetService.Item("DEV","a"+(char)0,"b")))));
        var dataset=datasets.create(new EvaluationDatasetService.Create("dataset fixture",List.of(dev,holdout)));
        try{
            assertEquals(1,dataset.devCount());assertEquals(1,dataset.holdoutCount());assertEquals(64,dataset.fingerprint().length());
            assertThrows(ResponseStatusException.class,()->datasets.createBatches(dataset.id(),new EvaluationDatasetService.BatchRequest("fixture",128,"HOLDOUT",0,2,1)));
            var created=datasets.createBatches(dataset.id(),new EvaluationDatasetService.BatchRequest("fixture",128,"HOLDOUT",0,1,2));
            assertNotNull(created.groupId());
            assertEquals(2,created.batchIds().size());assertEquals(12,created.maxCallAttempts());
            assertEquals(1536,created.requestedOutputCap());
            for(UUID id:created.batchIds()){
                assertEquals("DRAFT",state(id));
                assertEquals(dataset.fingerprint(),jdbc.queryForObject("SELECT dataset_fingerprint FROM acx_eval_batches WHERE id=?",String.class,id));
                assertEquals("2+2",jdbc.queryForObject("SELECT question FROM acx_eval_batch_items WHERE batch_id=?",String.class,id));
                assertEquals("4",jdbc.queryForObject("SELECT expected FROM acx_eval_batch_items WHERE batch_id=?",String.class,id));
            }
            var evidence=new DatasetRepeatEvidence(jdbc);
            assertEquals(1,evidence.groups(dataset.id()).size());
            var draft=evidence.report(dataset.id(),created.groupId());
            assertEquals(2,draft.pooled().runs());assertEquals(0,draft.pooled().validPairs());assertEquals("PARTIAL",draft.status());
            var reviews=new EvidenceReviewService(jdbc,evidence);
            assertFalse(reviews.gate(dataset.id(),created.groupId()).eligible());
            assertThrows(ResponseStatusException.class,()->reviews.review(dataset.id(),created.groupId(),new EvidenceReviewService.Request("ACCEPT_EVIDENCE","premature")));
            var rejection=reviews.review(dataset.id(),created.groupId(),new EvidenceReviewService.Request("REJECT_EVIDENCE","not enough data"));
            assertEquals(rejection.id(),reviews.history(dataset.id(),created.groupId()).getFirst().id());
            assertEquals(rejection.snapshot(),reviews.history(dataset.id(),created.groupId()).getFirst().snapshot());
            UUID batchId=created.batchIds().getFirst(),runId=UUID.randomUUID();
            String fp=jdbc.queryForObject("SELECT config_fingerprint FROM acx_eval_batches WHERE id=?",String.class,batchId);
            try{
                jdbc.update("INSERT INTO acx_eval_runs(id,model_id,model_name,question,expected,max_output_tokens,config_fingerprint,protocol_version) VALUES (?,?,?,?,?,?,?,?)",runId,"fixture","test-model","2+2","4",128,fp,EvaluationService.PROTOCOL_VERSION);
                jdbc.update("INSERT INTO acx_eval_results(run_id,mode,output,passed,calls,tokens,latency_ms,outcome) VALUES (?,'ACX','4',true,1,10,5,'PASSED'),(?,'RETRY_CONTROL','5',false,2,20,5,'ANSWER_MISMATCH')",runId,runId);
                jdbc.update("UPDATE acx_eval_batch_items SET state='DONE',run_id=? WHERE batch_id=?",runId,batchId);
                jdbc.update("UPDATE acx_eval_batches SET state='COMPLETED' WHERE id=?",batchId);
                var partial=evidence.report(dataset.id(),created.groupId());
                assertEquals(1,partial.pooled().validPairs());assertEquals(1.0,partial.pooled().accuracyDelta());
                assertEquals(0,partial.fullyObservedQuestions());assertNull(partial.questionMeanDelta());
                jdbc.update("UPDATE acx_eval_runs SET config_fingerprint=? WHERE id=?","f".repeat(64),runId);
                assertEquals(0,evidence.report(dataset.id(),created.groupId()).pooled().validPairs());
                jdbc.update("UPDATE acx_eval_runs SET config_fingerprint=? WHERE id=?",fp,runId);
                UUID other=created.batchIds().getLast();
                jdbc.update("UPDATE acx_eval_batch_items SET state='DONE',run_id=? WHERE batch_id=?",runId,other);
                assertEquals(0,evidence.report(dataset.id(),created.groupId()).pooled().validPairs());
                jdbc.update("UPDATE acx_eval_batch_items SET state='PENDING',run_id=NULL WHERE batch_id=?",other);
            }finally{
                jdbc.update("UPDATE acx_eval_batch_items SET run_id=NULL WHERE batch_id=?",batchId);
                jdbc.update("DELETE FROM acx_eval_runs WHERE id=?",runId);
            }
            var separate=datasets.createBatches(dataset.id(),new EvaluationDatasetService.BatchRequest("fixture",128,"HOLDOUT",0,1,1));
            assertNotEquals(created.groupId(),separate.groupId());
            assertEquals(2,evidence.groups(dataset.id()).size());
            assertEquals(2,evidence.report(dataset.id(),created.groupId()).pooled().runs());
            assertThrows(ResponseStatusException.class,()->datasets.delete(dataset.id()));
            assertNotEquals(dataset.fingerprint(),EvaluationDatasetService.fingerprint(List.of(holdout,dev)));
        }finally{
            jdbc.update("DELETE FROM acx_eval_group_reviews WHERE dataset_id=?",dataset.id());
            jdbc.update("DELETE FROM acx_eval_batches WHERE dataset_id=?",dataset.id());
            datasets.delete(dataset.id());
        }
    }

    @Test void repeatedBudgetSweepPreviewMatchesDraftsAndRejectsInvalidRepeats(){
        var gateway=mock(ModelGateway.class);
        var real=new ModelGateway("","","","http://127.0.0.1:11434/v1","fixture","");
        when(gateway.modelName("fixture")).thenReturn("test-model");
        when(gateway.configurationIdentity("fixture")).thenReturn(real.configurationIdentity("local"));
        var batches=new EvaluationBatchService(jdbc,gateway,tx);
        var datasets=new EvaluationDatasetService(jdbc,tx,batches);
        var policies=new cn.acx.cognitive.BudgetPolicyService(jdbc);
        var p=tx.execute(s->policies.create(new cn.acx.cognitive.BudgetPolicyService.Create("sweep A",64,128,256)));
        var q=tx.execute(s->policies.create(new cn.acx.cognitive.BudgetPolicyService.Create("sweep B",128,256,512)));
        var d=datasets.create(new EvaluationDatasetService.Create("sweep fixture",List.of(new EvaluationDatasetService.Item("DEV","q","a"))));
        try{
            var request=new EvaluationDatasetService.BudgetSweepRequest(List.of(p.id(),q.id()),"fixture",0,1,2);
            var preview=datasets.previewBudgetSweep(d.id(),request);
            assertEquals(4,preview.batches());assertEquals(8,preview.maxCallAttempts());assertEquals(2432,preview.requestedOutputCap());
            assertEquals(0L,jdbc.queryForObject("SELECT count(*) FROM acx_eval_batches WHERE dataset_id=?",Long.class,d.id()));
            assertThrows(ResponseStatusException.class,()->datasets.createBudgetSweep(d.id(),new EvaluationDatasetService.BudgetSweepRequest(List.of(p.id(),q.id()),"fixture",0,1,4)));
            var result=datasets.createBudgetSweep(d.id(),request);
            assertEquals(preview.batches(),result.batches().size());
            var restored=new EvaluationDatasetService(jdbc,tx,batches).sweepGroups(d.id()).getFirst();
            assertEquals(result.groupId(),restored.id());assertEquals(4,restored.draft());assertEquals(0,restored.missing());
            assertEquals(preview.requestedOutputCap(),result.requestedOutputCap());
            assertEquals(4L,jdbc.queryForObject("SELECT count(*) FROM acx_eval_batches WHERE dataset_id=? AND state='DRAFT'",Long.class,d.id()));
            assertEquals(1L,jdbc.queryForObject("SELECT count(DISTINCT config_fingerprint) FROM acx_eval_batches WHERE dataset_id=?",Long.class,d.id()));
            assertNull(batches.claim());
            var ids=result.batches().stream().map(EvaluationDatasetService.BudgetBatchResult::batchId).toList();
            assertThrows(ResponseStatusException.class,()->datasets.startBudgetSweep(d.id(),new EvaluationDatasetService.SweepStart(ids,8,2432,false)));
            assertThrows(ResponseStatusException.class,()->datasets.startBudgetSweep(d.id(),new EvaluationDatasetService.SweepStart(ids,8,2431,true)));
            assertThrows(ResponseStatusException.class,()->datasets.startBudgetSweep(d.id(),new EvaluationDatasetService.SweepStart(ids.subList(0,3),6,2432,true)));
            assertEquals(4L,jdbc.queryForObject("SELECT count(*) FROM acx_eval_batches WHERE dataset_id=? AND state='DRAFT'",Long.class,d.id()));
            assertThrows(ResponseStatusException.class,()->datasets.startBudgetSweep(d.id(),new EvaluationDatasetService.SweepStart(List.of(ids.get(0),ids.get(2)),4,1216,true)));
            var started=datasets.startBudgetSweep(d.id(),new EvaluationDatasetService.SweepStart(ids,8,2432,true));
            assertEquals(4,started.queued());
            var after=datasets.sweepGroups(d.id()).getFirst();assertEquals(4,after.ready());assertNotNull(after.startedAt());
            assertEquals(0,after.draft());
            assertEquals(4L,jdbc.queryForObject("SELECT count(*) FROM acx_eval_batches WHERE dataset_id=? AND state='READY'",Long.class,d.id()));
            assertThrows(ResponseStatusException.class,()->datasets.startBudgetSweep(d.id(),new EvaluationDatasetService.SweepStart(ids,8,2432,true)));
        }finally{
            jdbc.update("DELETE FROM acx_eval_batches WHERE dataset_id=?",d.id());
            datasets.delete(d.id());
            jdbc.update("DELETE FROM acx_budget_policies WHERE id IN (?,?)",p.id(),q.id());
        }
    }
    @Test void budgetBatchSharesQueueAndPreservesTrialProvenance(){
        var gateway=mock(ModelGateway.class);
        var real=new ModelGateway("","","","http://127.0.0.1:11434/v1","fixture","");
        when(gateway.modelName("fixture")).thenReturn("test-model");
        when(gateway.configurationIdentity("fixture")).thenReturn(real.configurationIdentity("local"));
        var batches=new EvaluationBatchService(jdbc,gateway,tx);
        var datasets=new EvaluationDatasetService(jdbc,tx,batches);
        var policies=new cn.acx.cognitive.BudgetPolicyService(jdbc);
        var policy=tx.execute(s->policies.create(new cn.acx.cognitive.BudgetPolicyService.Create("batch fixture",64,128,256)));
        var d=datasets.create(new EvaluationDatasetService.Create("fixture",List.of(new EvaluationDatasetService.Item("HOLDOUT","q","a"))));
        UUID id=null,trialId=null;
        try{
            var created=datasets.createBudgetBatch(d.id(),new EvaluationDatasetService.BudgetBatchRequest(policy.id(),"fixture","HOLDOUT",0,1));
            id=created.batchId();assertEquals(2,created.maxCallAttempts());assertEquals(576,created.requestedOutputCap());
            assertEquals("DRAFT",state(id));assertNull(batches.claim());
            batches.start(id);var claim=batches.claim();assertEquals(policy.id(),claim.budgetPolicyId());
            var stage=new EqualBudgetExperiment.Stage("a","PASSED",true,10L,2L,1,null);
            var report=new BudgetPolicyExperiment.Report(BudgetPolicyExperiment.PROTOCOL,"fixture",claim.configFingerprint(),policy,cn.acx.cognitive.TaskComplexity.assess("q",0,0,false),512,64,"BASELINE_FIRST",2,stage,stage,20L,0L,"OBSERVED_PAIR");
            var archive=new BudgetTrialArchive(jdbc);
            var request=new BudgetPolicyExperiment.Request(policy.id(),"fixture","q","a",true);
            jdbc.update("UPDATE acx_eval_batch_items SET lease_until=now()-interval '1 second' WHERE batch_id=?",id);
            assertThrows(ResponseStatusException.class,()->batches.commitBudgetTrial(claim,request,report,archive));
            assertEquals(0,archive.list(policy.id(),0).size());
            jdbc.update("UPDATE acx_eval_batch_items SET lease_until=now()+interval '1 minute' WHERE batch_id=?",id);
            batches.commitBudgetTrial(claim,request,report,archive);
            trialId=archive.list(policy.id(),0).getFirst().id();
            var stored=archive.get(trialId);
            assertThrows(ResponseStatusException.class,()->batches.commitBudgetTrial(claim,request,report,archive));
            assertEquals(1,archive.list(policy.id(),0).size());
            assertEquals("COMPLETED",state(id));
            assertEquals(trialId,jdbc.queryForObject("SELECT budget_trial_id FROM acx_eval_batch_items WHERE batch_id=?",UUID.class,id));
            assertNull(jdbc.queryForObject("SELECT run_id FROM acx_eval_batch_items WHERE batch_id=?",UUID.class,id));
            var items=(List<?>)batches.detail(id).get("items");
            assertEquals(2,((List<?>)((java.util.Map<?,?>)items.getFirst()).get("results")).size());
            assertThrows(ResponseStatusException.class,()->archive.delete(stored.id()));
            assertTrue(new DatasetRepeatEvidence(jdbc).groups(d.id()).isEmpty());
            var evidence=new BudgetBatchEvidence(jdbc);
            assertEquals(1,evidence.reports(d.id()).size());
            var summary=evidence.report(d.id(),id);
            assertTrue(summary.complete());assertEquals(1,summary.valid());assertFalse(summary.holdoutReady());
            var pilots=new BudgetPilotService(jdbc,evidence,policies,gateway);
            assertNull(pilots.current("fixture").policyId());
            UUID source=id;
            assertThrows(ResponseStatusException.class,()->tx.execute(s->pilots.change(new BudgetPilotService.Change("fixture",1,d.id(),source,source,true,"invalid"))));
            assertTrue(pilots.history("fixture").isEmpty());
            jdbc.update("UPDATE acx_budget_trial_runs SET config_fingerprint=? WHERE id=?","f".repeat(64),trialId);
            assertEquals(0,evidence.report(d.id(),id).valid());
            assertTrue(evidence.recommend(d.id(),"fixture",claim.configFingerprint(),0,1).candidates().isEmpty());
            assertThrows(ResponseStatusException.class,()->datasets.createBudgetSweep(d.id(),new EvaluationDatasetService.BudgetSweepRequest(List.of(policy.id(),policy.id()),"fixture",0,1)));
        }finally{
            if(id!=null)jdbc.update("DELETE FROM acx_eval_batches WHERE id=?",id);
            if(trialId!=null)jdbc.update("DELETE FROM acx_budget_trial_runs WHERE id=?",trialId);
            datasets.delete(d.id());jdbc.update("DELETE FROM acx_budget_policies WHERE id=?",policy.id());
        }
    }
}
