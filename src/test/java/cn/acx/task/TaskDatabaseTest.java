package cn.acx.task;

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
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

@EnabledIfEnvironmentVariable(named="ACX_TEST_DB_URL",matches=".+")
class TaskDatabaseTest {
    static JdbcTemplate jdbc;
    static TransactionTemplate tx;
    @BeforeAll static void setup(){
        var ds=new DriverManagerDataSource(System.getenv("ACX_TEST_DB_URL"),
            System.getenv("ACX_TEST_DB_USER"),System.getenv("ACX_TEST_DB_PASSWORD"));
        new ResourceDatabasePopulator(new ClassPathResource("schema.sql")).execute(ds);
        jdbc=new JdbcTemplate(ds);tx=new TransactionTemplate(new DataSourceTransactionManager(ds));
    }
    static ModelGateway.Answer answer(String content){return new ModelGateway.Answer(content,10L,8L,2L,"stop",1);}
    @Test void malformedPlannerFallsBackWithoutSecondCallAndDraftRequiresHumanAcceptance(){
        var model=mock(ModelGateway.class);
        when(model.modelName("fixture")).thenReturn("test-model");
        when(model.generateForModelName(eq("fixture"),eq("test-model"),anyList(),eq(768))).thenReturn(answer("unstructured text"));
        when(model.generateForModelName(eq("fixture"),eq("test-model"),anyList(),eq(1024))).thenReturn(answer("facts"),answer("checked delivery"));
        var service=new TaskService(jdbc,tx,model);
        var created=service.create(new TaskService.Create("fallback test","Deliver text","fixture",null));
        UUID id=(UUID)((java.util.Map<?,?>)created.get("task")).get("id");
        try{
            assertNull(service.claim());
            assertTrue(created.get("events").toString().contains("PLAN_FALLBACK"));
            verify(model,times(1)).generateForModelName(eq("fixture"),eq("test-model"),anyList(),eq(768));
            service.approve(id);
            service.execute(service.claim());
            service.execute(service.claim());
            assertEquals("REVIEW_REQUIRED",jdbc.queryForObject("SELECT state FROM acx_tasks WHERE id=?",String.class,id));
            assertEquals(1,service.queueSummary().reviewRequired());
            var artifacts=new TaskArtifactStore(jdbc,tx);
            assertThrows(org.springframework.web.server.ResponseStatusException.class,()->artifacts.ensure(id));
            assertThrows(org.springframework.web.server.ResponseStatusException.class,()->artifacts.read(id));
            assertThrows(org.springframework.web.server.ResponseStatusException.class,()->service.accept(id,new TaskService.Acceptance(false,"reviewed")));
            assertThrows(org.springframework.web.server.ResponseStatusException.class,()->service.accept(id,new TaskService.Acceptance(true,"")));
            assertTrue(service.accept(id,new TaskService.Acceptance(true,"reviewed")).get("events").toString().contains("DELIVERABLE_ACCEPTED"));
            assertEquals("COMPLETED",jdbc.queryForObject("SELECT state FROM acx_tasks WHERE id=?",String.class,id));
            assertArrayEquals("checked delivery".getBytes(java.nio.charset.StandardCharsets.UTF_8),artifacts.read(id).content());
            assertThrows(org.springframework.web.server.ResponseStatusException.class,()->service.accept(id,new TaskService.Acceptance(true,"duplicate")));
            assertEquals(3,jdbc.queryForObject("SELECT calls FROM acx_tasks WHERE id=?",Integer.class,id));
        }finally{jdbc.update("DELETE FROM acx_tasks WHERE id=?",id);}
    }
    @Test void preProviderCapacityDefersWithoutConsumingBudgetButUntypedFailureDoesNotRetry(){
        var model=mock(ModelGateway.class);
        when(model.modelName("fixture")).thenReturn("test-model");
        when(model.generateForModelName(eq("fixture"),eq("test-model"),anyList(),eq(768))).thenReturn(answer("1|-|A\n2|1|B"));
        when(model.generateForModelName(eq("fixture"),eq("test-model"),anyList(),eq(1024)))
            .thenThrow(new ModelGateway.InferenceCapacityUnavailable("local capacity"))
            .thenReturn(answer("facts"))
            .thenThrow(new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.TOO_MANY_REQUESTS,"ambiguous response"));
        var service=new TaskService(jdbc,tx,model);
        UUID id=(UUID)((java.util.Map<?,?>)service.create(new TaskService.Create("capacity safely deferred","goal","fixture",null)).get("task")).get("id");
        try{
            service.approve(id);
            var initial=service.claim();
            service.execute(initial);
            assertEquals("READY",jdbc.queryForObject("SELECT state FROM acx_tasks WHERE id=?",String.class,id));
            assertEquals(1,jdbc.queryForObject("SELECT calls FROM acx_tasks WHERE id=?",Integer.class,id));
            assertEquals(0,jdbc.queryForObject("SELECT attempt FROM acx_task_steps WHERE task_id=? AND step_no=1",Integer.class,id));
            assertTrue(jdbc.queryForObject("SELECT not_before>clock_timestamp() FROM acx_task_steps WHERE task_id=? AND step_no=1",Boolean.class,id));
            assertNull(service.claim());
            assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM acx_task_attempts WHERE task_id=?",Integer.class,id));
            service.execute(initial);
            verify(model,times(1)).generateForModelName(eq("fixture"),eq("test-model"),anyList(),eq(1024));
            jdbc.update("UPDATE acx_task_steps SET not_before=clock_timestamp()-interval '1 second' WHERE task_id=? AND step_no=1",id);
            var resumed=service.claim();assertNotEquals(initial.lease(),resumed.lease());
            service.execute(resumed);
            service.execute(service.claim());
            assertEquals("FAILED",jdbc.queryForObject("SELECT state FROM acx_tasks WHERE id=?",String.class,id));
            assertEquals(3,jdbc.queryForObject("SELECT calls FROM acx_tasks WHERE id=?",Integer.class,id));
            assertNull(service.claim(),"unknown provider outcome requires manual retry");
        }finally{jdbc.update("DELETE FROM acx_tasks WHERE id=?",id);}
    }
    @Test void downstreamCorruptionBlocksAllDispatchAndApproval(){
        var model=mock(ModelGateway.class);
        when(model.modelName("fixture")).thenReturn("test-model");
        when(model.generateForModelName(eq("fixture"),eq("test-model"),anyList(),eq(768))).thenReturn(answer("1|-|A\n2|1|B"));
        var service=new TaskService(jdbc,tx,model);
        UUID id=(UUID)((java.util.Map<?,?>)service.create(new TaskService.Create("full graph preflight","goal","fixture",null)).get("task")).get("id");
        try{
            jdbc.update("UPDATE acx_task_steps SET dependencies='' WHERE task_id=? AND step_no=2",id);
            assertEquals(Boolean.TRUE,service.detail(id).get("structurallyInvalid"));
            assertThrows(org.springframework.web.server.ResponseStatusException.class,()->service.approve(id));
            jdbc.update("UPDATE acx_task_steps SET dependencies='1' WHERE task_id=? AND step_no=2",id);
            service.approve(id);
            jdbc.update("UPDATE acx_task_steps SET dependencies='' WHERE task_id=? AND step_no=2",id);
            assertNull(service.claim());
            assertEquals("FAILED",jdbc.queryForObject("SELECT state FROM acx_tasks WHERE id=?",String.class,id));
            assertEquals(1,jdbc.queryForObject("SELECT calls FROM acx_tasks WHERE id=?",Integer.class,id));
            verify(model,never()).generateForModelName(eq("fixture"),eq("test-model"),anyList(),eq(1024));
        }finally{jdbc.update("DELETE FROM acx_tasks WHERE id=?",id);}
    }
    @Test void sameLeaseCannotDispatchTwiceAcrossServiceInstances() throws Exception {
        var model=mock(ModelGateway.class);
        when(model.modelName("fixture")).thenReturn("test-model");
        when(model.generateForModelName(eq("fixture"),eq("test-model"),anyList(),eq(768))).thenReturn(answer("1|-|分析\n2|1|综合"));
        var entered=new java.util.concurrent.CountDownLatch(1);
        var release=new java.util.concurrent.CountDownLatch(1);
        when(model.generateForModelName(eq("fixture"),eq("test-model"),anyList(),eq(1024))).thenAnswer(c->{
            entered.countDown();
            if(!release.await(10,java.util.concurrent.TimeUnit.SECONDS))throw new IllegalStateException("fixture timeout");
            return answer("analysis");
        });
        var service=new TaskService(jdbc,tx,model);
        UUID id=(UUID)((java.util.Map<?,?>)service.create(new TaskService.Create("single dispatch","Analyze","fixture",null)).get("task")).get("id");
        try(var pool=java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor()){
            service.approve(id);var claim=service.claim();
            var first=pool.submit(()->service.execute(claim));
            try{
                assertTrue(entered.await(5,java.util.concurrent.TimeUnit.SECONDS));
                var duplicate=pool.submit(()->new TaskService(jdbc,tx,model).execute(claim));
                duplicate.get(5,java.util.concurrent.TimeUnit.SECONDS);
                assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM acx_task_attempts WHERE task_id=? AND dispatched_at IS NOT NULL",Integer.class,id));
                verify(model,times(1)).generateForModelName(eq("fixture"),eq("test-model"),anyList(),eq(1024));
            }finally{release.countDown();}
            first.get(5,java.util.concurrent.TimeUnit.SECONDS);
            assertEquals("DONE",jdbc.queryForObject("SELECT state FROM acx_task_attempts WHERE task_id=? AND step_no=1",String.class,id));
        }finally{jdbc.update("DELETE FROM acx_tasks WHERE id=?",id);}
    }
    @Test void sharedDatabaseLimitsConcurrentLeasesAcrossTasks() throws Exception {
        var model=mock(ModelGateway.class);
        when(model.modelName("fixture")).thenReturn("test-model");
        when(model.generateForModelName(eq("fixture"),eq("test-model"),anyList(),eq(768))).thenReturn(answer("1|-|分析\n2|1|综合"));
        var service=new TaskService(jdbc,tx,model);
        var ids=new java.util.ArrayList<UUID>();
        try(var pool=java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor()){
            for(int i=0;i<3;i++){
                UUID id=(UUID)((java.util.Map<?,?>)service.create(new TaskService.Create("capacity "+i,"Analyze","fixture",null)).get("task")).get("id");
                ids.add(id);service.approve(id);
            }
            var claims=new java.util.ArrayList<java.util.concurrent.Future<TaskService.Claim>>();
            for(int i=0;i<3;i++)claims.add(pool.submit(()->new TaskService(jdbc,tx,model).claim()));
            var observed=new java.util.ArrayList<TaskService.Claim>();
            for(var c:claims){var claim=c.get(5,java.util.concurrent.TimeUnit.SECONDS);if(claim!=null)observed.add(claim);}
            assertEquals(2,observed.size());
            assertEquals(2,service.queueSummary().nodeLimit());assertEquals(2,service.queueSummary().activeNodes());
            assertNull(service.claim());service.cancel(observed.getFirst().taskId());assertNotNull(service.claim());
        }finally{for(var id:ids)jdbc.update("DELETE FROM acx_tasks WHERE id=?",id);}
    }
    @Test void customBudgetSurvivesRestartAndRejectsOverCapCheckpoint(){
        var model=mock(ModelGateway.class);
        when(model.modelName("fixture")).thenReturn("test-model");
        when(model.generateForModelName(eq("fixture"),eq("test-model"),anyList(),eq(768))).thenReturn(answer("1|-|分析\n2|1|综合"));
        when(model.generateForModelName(eq("fixture"),eq("test-model"),anyList(),eq(256))).thenReturn(
            new ModelGateway.Answer("over",300L,20L,280L,"stop",1),answer("analysis"),answer("final"));
        var service=new TaskService(jdbc,tx,model);
        assertThrows(org.springframework.web.server.ResponseStatusException.class,()->service.create(new TaskService.Create("invalid","Analyze","fixture",null,4,256)));
        verifyNoInteractions(model);
        UUID id=(UUID)((java.util.Map<?,?>)service.create(new TaskService.Create("custom cap","Analyze","fixture",null,5,256)).get("task")).get("id");
        try{
            service.approve(id);
            var restored=new TaskService(jdbc,tx,model);
            var first=restored.claim();assertEquals(256,first.nodeOutputTokens());restored.execute(first);
            var step=jdbc.queryForMap("SELECT state,completion_tokens FROM acx_task_steps WHERE task_id=? AND step_no=1",id);
            assertEquals("FAILED",step.get("state"));assertEquals(280L,step.get("completion_tokens"));
            assertEquals(5,jdbc.queryForObject("SELECT max_calls FROM acx_tasks WHERE id=?",Integer.class,id));
            restored.retry(id);
            assertNull(jdbc.queryForObject("SELECT completion_tokens FROM acx_task_steps WHERE task_id=? AND step_no=1",Long.class,id));
            assertEquals(280L,jdbc.queryForObject("SELECT completion_tokens FROM acx_task_attempts WHERE task_id=? AND step_no=1 AND attempt_no=1",Long.class,id));
            restored.execute(restored.claim());restored.execute(restored.claim());
            assertEquals("REVIEW_REQUIRED",jdbc.queryForObject("SELECT state FROM acx_tasks WHERE id=?",String.class,id));
            verify(model,times(3)).generateForModelName(eq("fixture"),eq("test-model"),anyList(),eq(256));
            var attempts=jdbc.queryForList("SELECT state FROM acx_task_attempts WHERE task_id=? ORDER BY step_no,attempt_no",String.class,id);
            assertEquals(List.of("FAILED","DONE","DONE"),attempts);
            var records=(List<?>)restored.detail(id).get("attempts");
            assertEquals(3,records.size());
            assertFalse(((java.util.Map<?,?>)records.getFirst()).containsKey("lease_id"));
        }finally{jdbc.update("DELETE FROM acx_tasks WHERE id=?",id);}
    }
    @Test void approvalAndCheckpointSurviveServiceReconstruction(){
        var model=mock(ModelGateway.class);
        when(model.modelName("fixture")).thenReturn("test-model");
        when(model.generateForModelName(eq("fixture"),eq("test-model"),anyList(),eq(768))).thenReturn(answer("1|-|分析\n2|1|综合"));
        when(model.generateForModelName(eq("fixture"),eq("test-model"),anyList(),eq(1024))).thenReturn(answer("analysis"),answer("wrong"),answer("42"));
        var service=new TaskService(jdbc,tx,model);
        var created=service.create(new TaskService.Create("checkpoint test","Find answer","fixture","42"));
        var task=(java.util.Map<?,?>)created.get("task"); UUID id=(UUID)task.get("id");
        try{
            assertNull(service.claim(),"draft must not execute");
            assertThrows(org.springframework.web.server.ResponseStatusException.class,()->new TaskArtifactStore(jdbc,tx).ensure(id));
            service.approve(id);
            var first=service.claim();assertEquals(1,first.number());
            var runningSteps=(List<?>)service.detail(id).get("steps");
            var runningStep=(java.util.Map<?,?>)runningSteps.getFirst();
            assertEquals("RUNNING",runningStep.get("state"));
            assertFalse(runningStep.containsKey("lease_id"));
            assertFalse(runningStep.containsKey("lease_until"));
            assertNotNull(jdbc.queryForObject("SELECT lease_id FROM acx_task_steps WHERE task_id=? AND step_no=1",UUID.class,id));
            service.execute(first);
            service=new TaskService(jdbc,tx,model);
            var second=service.claim();assertEquals(2,second.number());assertTrue(second.inputs().getFirst().contains("analysis"));
            service.execute(second);
            assertEquals("FAILED",((java.util.Map<?,?>)service.detail(id).get("task")).get("state"));
            service.retry(id);
            var retry=service.claim();assertEquals(2,retry.number());service.execute(retry);
            var done=(java.util.Map<?,?>)service.detail(id).get("task");
            assertEquals("COMPLETED",done.get("state"));assertEquals(4,done.get("calls"));
            assertEquals(40L,done.get("tokens"));
            var artifacts=new TaskArtifactStore(jdbc,tx);
            var file=artifacts.read(id);
            assertArrayEquals("42".getBytes(java.nio.charset.StandardCharsets.UTF_8),file.content());
            assertEquals(TaskArtifactStore.sha256(file.content()),file.metadata().sha256());
            assertEquals(file.metadata(),artifacts.ensure(id));
            var word=artifacts.export(id,"DOCX");
            assertTrue(word.metadata().filename().endsWith(".docx"));
            assertEquals(TaskArtifactStore.sha256(word.content()),word.metadata().sha256());
            assertArrayEquals(word.content(),artifacts.export(id,"DOCX").content());
            var excel=artifacts.export(id,"XLSX");
            assertTrue(excel.metadata().filename().endsWith(".xlsx"));
            assertEquals(TaskArtifactStore.sha256(excel.content()),excel.metadata().sha256());
            assertArrayEquals(excel.content(),artifacts.export(id,"XLSX").content());
            var pdf=artifacts.export(id,"PDF");
            assertTrue(pdf.metadata().filename().endsWith(".pdf"));
            assertEquals(TaskArtifactStore.sha256(pdf.content()),pdf.metadata().sha256());
            assertArrayEquals(pdf.content(),artifacts.export(id,"PDF").content());
            var ppt=artifacts.export(id,"PPTX");
            assertTrue(ppt.metadata().filename().endsWith(".pptx"));
            assertEquals(TaskArtifactStore.sha256(ppt.content()),ppt.metadata().sha256());
            assertArrayEquals(ppt.content(),artifacts.export(id,"PPTX").content());
            var md=artifacts.export(id,"MD");
            assertTrue(md.metadata().filename().endsWith(".md"));
            assertArrayEquals(file.content(),md.content());
            var bundle=artifacts.export(id,"ZIP");
            assertTrue(bundle.metadata().filename().endsWith(".zip"));
            assertEquals(TaskArtifactStore.sha256(bundle.content()),bundle.metadata().sha256());
            assertArrayEquals(bundle.content(),artifacts.export(id,"ZIP").content());
            assertThrows(org.springframework.web.server.ResponseStatusException.class,()->artifacts.export(id,"HTML"));
            var library=artifacts.list("checkpoint test",0);
            assertEquals(1,library.items().size());assertEquals(file.metadata(),library.items().getFirst().artifact());
            assertTrue(artifacts.list("%",0).items().isEmpty());
            assertThrows(org.springframework.web.server.ResponseStatusException.class,()->artifacts.list("",-1));
            jdbc.update("UPDATE acx_task_artifacts SET content=? WHERE task_id=?","43".getBytes(java.nio.charset.StandardCharsets.UTF_8),id);
            assertThrows(org.springframework.web.server.ResponseStatusException.class,()->artifacts.read(id));
            assertThrows(org.springframework.web.server.ResponseStatusException.class,()->artifacts.ensure(id));
            assertThrows(org.springframework.web.server.ResponseStatusException.class,()->artifacts.export(id,"DOCX"));
            assertThrows(org.springframework.web.server.ResponseStatusException.class,()->artifacts.export(id,"ZIP"));
            assertThrows(org.springframework.web.server.ResponseStatusException.class,()->artifacts.export(id,"MD"));
            jdbc.update("DELETE FROM acx_task_artifacts WHERE task_id=?",id);
            assertEquals(file.metadata().sha256(),artifacts.ensure(id).sha256());
        }finally{jdbc.update("DELETE FROM acx_tasks WHERE id=?",id);}
    }
    @Test void expiredLeaseRequiresManualRetryAndRejectsLateOutput(){
        var model=mock(ModelGateway.class);
        when(model.modelName("fixture")).thenReturn("test-model");
        when(model.generateForModelName(eq("fixture"),eq("test-model"),anyList(),eq(768))).thenReturn(answer("1|-|分析\n2|1|综合"));
        when(model.generateForModelName(eq("fixture"),eq("test-model"),anyList(),eq(1024))).thenReturn(answer("late"));
        var service=new TaskService(jdbc,tx,model);
        var task=(java.util.Map<?,?>)service.create(new TaskService.Create("lease test","Analyze","fixture",null)).get("task");
        UUID id=(UUID)task.get("id");
        try{
            service.approve(id);var claim=service.claim();
            jdbc.update("UPDATE acx_task_steps SET lease_until=now()-interval '1 second' WHERE task_id=?",id);
            assertNull(service.claim());service.execute(claim);
            var failed=(java.util.Map<?,?>)service.detail(id).get("task");
            assertEquals("FAILED",failed.get("state"));assertNull(failed.get("tokens"));
            assertEquals("UNKNOWN",jdbc.queryForObject("SELECT state FROM acx_task_attempts WHERE task_id=? AND step_no=1 AND attempt_no=1",String.class,id));
        }finally{jdbc.update("DELETE FROM acx_tasks WHERE id=?",id);}
    }

    @Test void completionRejectsExpiredLeaseBeforeNextSchedulerSweep(){
        var model=mock(ModelGateway.class);
        when(model.modelName("fixture")).thenReturn("test-model");
        when(model.generateForModelName(eq("fixture"),eq("test-model"),anyList(),eq(768))).thenReturn(answer("1|-|分析\n2|1|综合"));
        when(model.generateForModelName(eq("fixture"),eq("test-model"),anyList(),eq(1024))).thenReturn(answer("late output"));
        var service=new TaskService(jdbc,tx,model);
        UUID id=(UUID)((java.util.Map<?,?>)service.create(new TaskService.Create("late completion test","Analyze","fixture",null)).get("task")).get("id");
        try{
            service.approve(id);
            var claim=service.claim();
            jdbc.update("UPDATE acx_task_steps SET lease_until=now()-interval '1 second' WHERE task_id=?",id);
            service.execute(claim);
            var failed=(java.util.Map<?,?>)service.detail(id).get("task");
            assertEquals("FAILED",failed.get("state"));
            assertNull(failed.get("tokens"));
            var step=jdbc.queryForMap("SELECT state,output FROM acx_task_steps WHERE task_id=? AND step_no=1",id);
            assertEquals("FAILED",step.get("state"));
            assertNull(step.get("output"));
            service.retry(id);
            assertEquals("PENDING",jdbc.queryForObject("SELECT state FROM acx_task_steps WHERE task_id=? AND step_no=1",String.class,id));
        }finally{jdbc.update("DELETE FROM acx_tasks WHERE id=?",id);}
    }
    @Test void renamedModelCannotApproveOrRetryTask(){
        var model=mock(ModelGateway.class);
        when(model.modelName("fixture")).thenReturn("test-model");
        when(model.generateForModelName(eq("fixture"),eq("test-model"),anyList(),eq(768))).thenReturn(answer("1|-|分析\n2|1|综合"));
        when(model.generateForModelName(eq("fixture"),eq("test-model"),anyList(),eq(1024))).thenReturn(answer(""));
        var service=new TaskService(jdbc,tx,model);
        UUID id=(UUID)((java.util.Map<?,?>)service.create(new TaskService.Create("model change test","Analyze","fixture",null)).get("task")).get("id");
        try{
            when(model.modelName("fixture")).thenReturn("renamed");
            assertThrows(org.springframework.web.server.ResponseStatusException.class,()->service.approve(id));
            assertEquals("DRAFT",jdbc.queryForObject("SELECT state FROM acx_tasks WHERE id=?",String.class,id));
            when(model.modelName("fixture")).thenReturn("test-model");
            service.approve(id);
            service.execute(service.claim());
            when(model.modelName("fixture")).thenReturn("renamed");
            assertThrows(org.springframework.web.server.ResponseStatusException.class,()->service.retry(id));
            assertEquals("FAILED",jdbc.queryForObject("SELECT state FROM acx_tasks WHERE id=?",String.class,id));
            assertEquals(2,jdbc.queryForObject("SELECT calls FROM acx_tasks WHERE id=?",Integer.class,id));
        }finally{jdbc.update("DELETE FROM acx_tasks WHERE id=?",id);}
    }

    @Test void missingLeaseIsRecoveredWithoutAutomaticRetry(){
        var model=mock(ModelGateway.class);
        when(model.modelName("fixture")).thenReturn("test-model");
        when(model.generateForModelName(eq("fixture"),eq("test-model"),anyList(),eq(768))).thenReturn(answer("1|-|分析\n2|1|综合"));
        var service=new TaskService(jdbc,tx,model);
        UUID id=(UUID)((java.util.Map<?,?>)service.create(new TaskService.Create("missing lease test","Analyze","fixture",null)).get("task")).get("id");
        try{
            service.approve(id);
            assertNotNull(service.claim());
            jdbc.update("UPDATE acx_task_steps SET lease_until=NULL WHERE task_id=? AND step_no=1",id);
            assertNull(service.claim());
            var task=(java.util.Map<?,?>)service.detail(id).get("task");
            assertEquals("FAILED",task.get("state"));
            assertNull(task.get("tokens"));
            assertEquals("FAILED",jdbc.queryForObject("SELECT state FROM acx_task_steps WHERE task_id=? AND step_no=1",String.class,id));
        }finally{jdbc.update("DELETE FROM acx_tasks WHERE id=?",id);}
    }
    @Test void usageOverflowDoesNotDiscardCompletedCheckpoint(){
        var model=mock(ModelGateway.class);
        when(model.modelName("fixture")).thenReturn("test-model");
        when(model.generateForModelName(eq("fixture"),eq("test-model"),anyList(),eq(768))).thenReturn(answer("1|-|分析\n2|1|综合"));
        when(model.generateForModelName(eq("fixture"),eq("test-model"),anyList(),eq(1024))).thenReturn(answer("analysis"));
        var service=new TaskService(jdbc,tx,model);
        UUID id=(UUID)((java.util.Map<?,?>)service.create(new TaskService.Create("overflow test","Analyze","fixture",null)).get("task")).get("id");
        try{
            service.approve(id);
            jdbc.update("UPDATE acx_tasks SET tokens=? WHERE id=?",Long.MAX_VALUE,id);
            service.execute(service.claim());
            var task=(java.util.Map<?,?>)service.detail(id).get("task");
            assertEquals("READY",task.get("state"));
            assertNull(task.get("tokens"));
            assertEquals("DONE",jdbc.queryForObject("SELECT state FROM acx_task_steps WHERE task_id=? AND step_no=1",String.class,id));
        }finally{jdbc.update("DELETE FROM acx_tasks WHERE id=?",id);}
    }
    @Test void retryRequiresBudgetForEveryRemainingNode(){
        var model=mock(ModelGateway.class);
        when(model.modelName("fixture")).thenReturn("test-model");
        when(model.generateForModelName(eq("fixture"),eq("test-model"),anyList(),eq(768))).thenReturn(answer("1|-|分析\n2|1|综合"));
        when(model.generateForModelName(eq("fixture"),eq("test-model"),anyList(),eq(1024))).thenReturn(answer(""),answer("analysis"),answer("done"));
        var service=new TaskService(jdbc,tx,model);
        UUID id=(UUID)((java.util.Map<?,?>)service.create(new TaskService.Create("retry budget test","Analyze","fixture",null)).get("task")).get("id");
        try{
            service.approve(id);
            service.execute(service.claim());
            jdbc.update("UPDATE acx_tasks SET max_calls=3 WHERE id=?",id);
            var failure=assertThrows(org.springframework.web.server.ResponseStatusException.class,()->service.retry(id));
            assertEquals(409,failure.getStatusCode().value());
            assertEquals("FAILED",jdbc.queryForObject("SELECT state FROM acx_tasks WHERE id=?",String.class,id));
            assertEquals("FAILED",jdbc.queryForObject("SELECT state FROM acx_task_steps WHERE task_id=? AND step_no=1",String.class,id));
            assertEquals(2,jdbc.queryForObject("SELECT calls FROM acx_tasks WHERE id=?",Integer.class,id));
            jdbc.update("UPDATE acx_tasks SET max_calls=4 WHERE id=?",id);
            service.retry(id);
            service.execute(service.claim());
            service.execute(service.claim());
            assertEquals("REVIEW_REQUIRED",jdbc.queryForObject("SELECT state FROM acx_tasks WHERE id=?",String.class,id));
            assertEquals(4,jdbc.queryForObject("SELECT calls FROM acx_tasks WHERE id=?",Integer.class,id));
        }finally{jdbc.update("DELETE FROM acx_tasks WHERE id=?",id);}
    }
    @Test void corruptDependencyIsIsolatedAndCannotBeRetried(){
        var model=mock(ModelGateway.class);
        when(model.modelName("fixture")).thenReturn("test-model");
        when(model.generateForModelName(eq("fixture"),eq("test-model"),anyList(),eq(768))).thenReturn(answer("1|-|分析\n2|1|综合"));
        var service=new TaskService(jdbc,tx,model);
        UUID id=(UUID)((java.util.Map<?,?>)service.create(new TaskService.Create("invalid dependency test","Analyze","fixture",null)).get("task")).get("id");
        try{
            service.approve(id);
            jdbc.update("UPDATE acx_task_steps SET dependencies='broken' WHERE task_id=? AND step_no=1",id);
            assertNull(service.claim());
            var detail=service.detail(id);
            assertEquals(Boolean.TRUE,detail.get("structurallyInvalid"));
            assertEquals("FAILED",((java.util.Map<?,?>)detail.get("task")).get("state"));
            assertEquals("FAILED",jdbc.queryForObject("SELECT state FROM acx_task_steps WHERE task_id=? AND step_no=1",String.class,id));
            assertThrows(org.springframework.web.server.ResponseStatusException.class,()->service.retry(id));
            assertEquals(1,jdbc.queryForObject("SELECT calls FROM acx_tasks WHERE id=?",Integer.class,id));
            verify(model,never()).generateForModelName(eq("fixture"),eq("test-model"),anyList(),eq(1024));
        }finally{jdbc.update("DELETE FROM acx_tasks WHERE id=?",id);}
    }
    @Test void sameNameEndpointChangeCannotApproveOrDispatchPinnedTask(){
        var model=mock(ModelGateway.class);
        var original=new ModelGateway("https://api.example.com/v1","test-model","key","","","");
        var changed=new ModelGateway("https://other.example.com/v1","test-model","key","","","");
        Object identity=original.configurationIdentity("cloud"),replacement=changed.configurationIdentity("cloud");
        when(model.modelName("cloud")).thenReturn("test-model");
        when(model.configurationIdentity("cloud")).thenReturn(identity);
        when(model.generateForConfiguration(eq("cloud"),same(identity),anyList(),eq(768))).thenReturn(answer("1|-|分析\n2|1|综合"));
        var service=new TaskService(jdbc,tx,model);
        UUID id=(UUID)((java.util.Map<?,?>)service.create(new TaskService.Create("pinned task","Analyze","cloud",null)).get("task")).get("id");
        try{
            assertEquals(ModelGateway.evaluationFingerprint(identity),jdbc.queryForObject("SELECT config_fingerprint FROM acx_tasks WHERE id=?",String.class,id));
            when(model.configurationIdentity("cloud")).thenReturn(replacement);
            assertThrows(org.springframework.web.server.ResponseStatusException.class,()->service.approve(id));
            when(model.configurationIdentity("cloud")).thenReturn(identity);
            service.approve(id);
            var claim=service.claim();
            assertNotNull(claim);
            assertTrue(Boolean.TRUE.equals(jdbc.queryForObject("SELECT lease_until>now()+interval '300 seconds' FROM acx_task_steps WHERE task_id=? AND step_no=1",Boolean.class,id)));
            when(model.configurationIdentity("cloud")).thenReturn(replacement);
            service.execute(claim);
            assertEquals("FAILED",jdbc.queryForObject("SELECT state FROM acx_tasks WHERE id=?",String.class,id));
            verify(model,never()).generateForConfiguration(eq("cloud"),any(),anyList(),eq(1024));
            assertThrows(org.springframework.web.server.ResponseStatusException.class,()->service.retry(id));
        }finally{jdbc.update("DELETE FROM acx_tasks WHERE id=?",id);}
    }

    @Test void malformedTrailingDependencyDelimiterStopsBeforeProviderDispatch(){
        var model=mock(ModelGateway.class);
        when(model.modelName("fixture")).thenReturn("test-model");
        when(model.generateForModelName(eq("fixture"),eq("test-model"),anyList(),eq(768))).thenReturn(answer("1|-|分析\n2|1|综合"));
        when(model.generateForModelName(eq("fixture"),eq("test-model"),anyList(),eq(1024))).thenReturn(answer("checkpoint"));
        var service=new TaskService(jdbc,tx,model);
        UUID id=(UUID)((java.util.Map<?,?>)service.create(new TaskService.Create("dependency fixture","Analyze","fixture",null)).get("task")).get("id");
        try{
            service.approve(id);
            var first=service.claim();
            assertNotNull(first);
            service.execute(first);
            jdbc.update("UPDATE acx_task_steps SET dependencies='1,' WHERE task_id=? AND step_no=2",id);
            assertNull(service.claim());
            assertEquals(Boolean.TRUE,service.detail(id).get("structurallyInvalid"));
            assertEquals("FAILED",jdbc.queryForObject("SELECT state FROM acx_tasks WHERE id=?",String.class,id));
            verify(model,times(1)).generateForModelName(eq("fixture"),eq("test-model"),anyList(),eq(1024));
        }finally{jdbc.update("DELETE FROM acx_tasks WHERE id=?",id);}
    }

    @Test void independentDagNodesCanRunTogetherAndJoinWaitsForBoth(){
        var model=mock(ModelGateway.class);
        when(model.modelName("fixture")).thenReturn("test-model");
        when(model.generateForModelName(eq("fixture"),eq("test-model"),anyList(),eq(768))).thenReturn(answer("1|-|A\n2|-|B\n3|1,2|join"));
        when(model.generateForModelName(eq("fixture"),eq("test-model"),anyList(),eq(1024))).thenReturn(answer("first"),answer("second"),answer("final"));
        var service=new TaskService(jdbc,tx,model);
        UUID id=(UUID)((java.util.Map<?,?>)service.create(new TaskService.Create("parallel","goal","fixture","final")).get("task")).get("id");
        try{
            service.approve(id);
            var a=service.claim();var b=service.claim();
            assertEquals(1,a.number());assertEquals(2,b.number());assertNotEquals(a.lease(),b.lease());
            assertNull(service.claim());service.execute(b);assertNull(service.claim());
            service.execute(a);var join=service.claim();assertEquals(3,join.number());assertEquals(2,join.inputs().size());
            service.execute(join);
            assertEquals("COMPLETED",((java.util.Map<?,?>)service.detail(id).get("task")).get("state"));
            assertEquals(4,jdbc.queryForObject("SELECT calls FROM acx_tasks WHERE id=?",Integer.class,id));
        }finally{jdbc.update("DELETE FROM acx_tasks WHERE id=?",id);}
    }
    @Test void failedParallelNodeInvalidatesSiblingLease(){
        var model=mock(ModelGateway.class);
        when(model.modelName("fixture")).thenReturn("test-model");
        when(model.generateForModelName(eq("fixture"),eq("test-model"),anyList(),eq(768))).thenReturn(answer("1|-|A\n2|-|B\n3|1,2|join"));
        when(model.generateForModelName(eq("fixture"),eq("test-model"),anyList(),eq(1024))).thenReturn(answer(""),answer("late"));
        var service=new TaskService(jdbc,tx,model);
        UUID id=(UUID)((java.util.Map<?,?>)service.create(new TaskService.Create("parallel failure","goal","fixture",null)).get("task")).get("id");
        try{
            service.approve(id);var a=service.claim();var b=service.claim();
            service.execute(a);service.execute(b);
            verify(model,times(1)).generateForModelName(eq("fixture"),eq("test-model"),anyList(),eq(1024));
            assertEquals("FAILED",jdbc.queryForObject("SELECT state FROM acx_tasks WHERE id=?",String.class,id));
            assertEquals(2,jdbc.queryForObject("SELECT count(*) FROM acx_task_steps WHERE task_id=? AND state='FAILED'",Integer.class,id));
            assertNull(jdbc.queryForObject("SELECT tokens FROM acx_tasks WHERE id=?",Long.class,id));
            assertNull(service.claim());
        }finally{jdbc.update("DELETE FROM acx_tasks WHERE id=?",id);}
    }

    @Test void dispatchPausePreservesCheckpointAndRecoversMissingLease(){
        var model=mock(ModelGateway.class);
        when(model.modelName("fixture")).thenReturn("test-model");
        when(model.generateForModelName(eq("fixture"),eq("test-model"),anyList(),eq(768))).thenReturn(answer("1|-|A\n2|1|B"));
        when(model.generateForModelName(eq("fixture"),eq("test-model"),anyList(),eq(1024))).thenReturn(answer("first"),answer("final"));
        var service=new TaskService(jdbc,tx,model);
        var gate=new TaskDispatchGate(jdbc,tx);
        var initial=gate.state();
        UUID id=(UUID)((java.util.Map<?,?>)service.create(new TaskService.Create("dispatch pause","goal","fixture",null)).get("task")).get("id");
        try{
            service.approve(id);
            var first=service.claim();assertNotNull(first);
            var paused=gate.change(new cn.acx.security.VersionedPausePolicy.Change(true,initial.revision(),true,"maintenance"));
            service.execute(first);
            assertNull(service.claim());
            assertEquals(2,jdbc.queryForObject("SELECT calls FROM acx_tasks WHERE id=?",Integer.class,id));
            assertEquals("DONE",jdbc.queryForObject("SELECT state FROM acx_task_steps WHERE task_id=? AND step_no=1",String.class,id));
            assertEquals(paused,new TaskDispatchGate(jdbc,tx).state());
            assertThrows(org.springframework.web.server.ResponseStatusException.class,()->gate.change(new cn.acx.security.VersionedPausePolicy.Change(false,initial.revision(),true,"stale")));
            var resumed=gate.change(new cn.acx.security.VersionedPausePolicy.Change(false,paused.revision(),true,"resume"));
            var second=service.claim();assertEquals(2,second.number());
            gate.change(new cn.acx.security.VersionedPausePolicy.Change(true,resumed.revision(),true,"second pause"));
            jdbc.update("UPDATE acx_task_steps SET lease_id=NULL WHERE task_id=? AND step_no=2",id);
            assertNull(service.claim());
            assertEquals("FAILED",jdbc.queryForObject("SELECT state FROM acx_tasks WHERE id=?",String.class,id));
            assertEquals(3,gate.history().stream().filter(e->e.revision()>initial.revision()).count());
            verify(model,times(1)).generateForModelName(eq("fixture"),eq("test-model"),anyList(),eq(1024));
        }finally{
            jdbc.update("DELETE FROM acx_tasks WHERE id=?",id);
            jdbc.update("DELETE FROM acx_task_dispatch_events WHERE revision>?",initial.revision());
            jdbc.update("UPDATE acx_task_dispatch_policy SET paused=?,revision=? WHERE singleton=1",initial.paused(),initial.revision());
        }
    }
    @Test void invalidTaskInputRejectedBeforeProviderDispatch(){
        var model=mock(ModelGateway.class);
        var service=new TaskService(jdbc,tx,model);
        assertThrows(org.springframework.web.server.ResponseStatusException.class,()->service.create(new TaskService.Create("title","bad"+(char)0,"fixture",null)));
        assertThrows(org.springframework.web.server.ResponseStatusException.class,()->service.create(new TaskService.Create("title","goal","",null)));
        verifyNoInteractions(model);
    }
}
