package cn.acx.context;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.core.io.ClassPathResource;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named="ACX_TEST_DB_URL",matches=".+")
class ContextRevisionDatabaseTest {
    @Test void revisionProtectsEditsAndInvalidatesOnlyChangedBodyVectors(){
        var ds=new DriverManagerDataSource(System.getenv("ACX_TEST_DB_URL"),System.getenv("ACX_TEST_DB_USER"),System.getenv("ACX_TEST_DB_PASSWORD"));
        new ResourceDatabasePopulator(new ClassPathResource("schema.sql")).execute(ds);
        var jdbc=new JdbcTemplate(ds);
        var tx=new TransactionTemplate(new DataSourceTransactionManager(ds));
        var store=new ContextStore(jdbc);var vectors=new VectorStore(jdbc);
        String old="旧版资料 "+UUID.randomUUID(), revised="新版本资料 "+UUID.randomUUID();
        var item=tx.execute(s->store.create(new ContextStore.Create("MEMORY","Fixture","confirmed",old)));
        assertNotNull(item);assertEquals(1,item.revision());
        try {
            String fingerprint="a".repeat(64);
            assertTrue(vectors.save(item.id(),0,old,fingerprint,new double[]{1,0}));
            var meta=tx.execute(s->store.update(item.id(),new ContextStore.Update("Updated","confirmed",old,1)));
            assertEquals(2,meta.revision());
            assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM acx_context_vectors WHERE item_id=?",Integer.class,item.id()));
            var edit=tx.execute(s->store.update(item.id(),new ContextStore.Update("Updated","confirmed",revised,2)));
            assertEquals(3,edit.revision());
            assertEquals("MEMORY",edit.kind());
            assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM acx_context_vectors WHERE item_id=?",Integer.class,item.id()));
            assertFalse(vectors.save(item.id(),0,old,fingerprint,new double[]{1,0}));
            assertTrue(vectors.save(item.id(),0,revised,fingerprint,new double[]{1,0}));
            var conflict=assertThrows(ResponseStatusException.class,()->tx.execute(s->store.update(item.id(),new ContextStore.Update("Stale","confirmed",old,2))));
            assertEquals(409,conflict.getStatusCode().value());
            assertEquals(revised,new ContextStore(jdbc).get(item.id()).content());
            assertEquals(revised,jdbc.queryForObject("SELECT content FROM acx_context_chunks WHERE item_id=? AND chunk_index=0",String.class,item.id()));
        } finally {jdbc.update("DELETE FROM acx_context_items WHERE id=?",item.id());}
    }
    @Test void exactMemoryDuplicatesAreRejectedWithoutDeletingOrMergingRecords(){
        var ds=new DriverManagerDataSource(System.getenv("ACX_TEST_DB_URL"),System.getenv("ACX_TEST_DB_USER"),System.getenv("ACX_TEST_DB_PASSWORD"));
        new ResourceDatabasePopulator(new ClassPathResource("schema.sql")).execute(ds);
        var jdbc=new JdbcTemplate(ds);
        var tx=new TransactionTemplate(new DataSourceTransactionManager(ds));
        var store=new ContextStore(jdbc);
        String text="memory "+UUID.randomUUID(),other="other "+UUID.randomUUID();
        var first=tx.execute(s->store.create(new ContextStore.Create("MEMORY","fixture","confirmed",text)));
        try {
            var error=assertThrows(ResponseStatusException.class,()->tx.execute(s->store.create(new ContextStore.Create("MEMORY","duplicate","other source",text))));
            assertEquals(409,error.getStatusCode().value());
            var second=tx.execute(s->store.create(new ContextStore.Create("MEMORY","fixture","confirmed",other)));
            try {
                assertThrows(ResponseStatusException.class,()->tx.execute(s->store.update(second.id(),new ContextStore.Update("fixture","confirmed",text,1))));
                assertEquals(other,store.get(second.id()).content());
                assertEquals(1,store.get(second.id()).revision());
                assertEquals(text,store.get(first.id()).content());
                var meta=tx.execute(s->store.update(first.id(),new ContextStore.Update("updated","confirmed",text,1)));
                assertEquals(2,meta.revision());
            } finally {jdbc.update("DELETE FROM acx_context_items WHERE id=?",second.id());}
        } finally {jdbc.update("DELETE FROM acx_context_items WHERE id=?",first.id());}
    }

    @Test void memoryReviewIsReadOnlyAndExcludesKnowledgeAndCurrentRevision(){
        var ds=new DriverManagerDataSource(System.getenv("ACX_TEST_DB_URL"),System.getenv("ACX_TEST_DB_USER"),System.getenv("ACX_TEST_DB_PASSWORD"));
        new ResourceDatabasePopulator(new ClassPathResource("schema.sql")).execute(ds);
        var jdbc=new JdbcTemplate(ds);
        var tx=new TransactionTemplate(new DataSourceTransactionManager(ds));
        var store=new ContextStore(jdbc);
        var body="Memory fixture "+UUID.randomUUID();
        var memory=tx.execute(s->store.create(new ContextStore.Create("MEMORY","Review fixture","confirmed",body)));
        var knowledge=tx.execute(s->store.create(new ContextStore.Create("KNOWLEDGE","Review fixture","document",body)));
        try{
            var service=new MemoryReviewService(jdbc);
            var request=new MemoryReviewService.Request("Review fixture",body,null);
            var report=service.review(request);
            assertTrue(report.matches().stream().anyMatch(m->m.id().equals(memory.id())&&m.reason().equals("EXACT_BODY")));
            assertTrue(report.matches().stream().noneMatch(m->m.id().equals(knowledge.id())));
            assertTrue(service.review(new MemoryReviewService.Request(request.title(),body,memory.id())).matches().stream().noneMatch(m->m.id().equals(memory.id())));
            assertEquals(1,store.get(memory.id()).revision());
            assertThrows(ResponseStatusException.class,()->tx.execute(s->store.update(memory.id(),new ContextStore.Update("fixture","confirmed","invalid"+(char)0,1))));
            assertThrows(ResponseStatusException.class,()->tx.execute(s->store.create(new ContextStore.Create("MEMORY","invisible","fixture",String.valueOf((char)0x200B)))));
            assertEquals(body,store.get(memory.id()).content());
        }finally{jdbc.update("DELETE FROM acx_context_items WHERE id IN (?,?)",memory.id(),knowledge.id());}
    }

    @Test void revisionHistoryIsBoundedRestorableAndDeletedWithDocument(){
        var ds=new DriverManagerDataSource(System.getenv("ACX_TEST_DB_URL"),System.getenv("ACX_TEST_DB_USER"),System.getenv("ACX_TEST_DB_PASSWORD"));
        new ResourceDatabasePopulator(new ClassPathResource("schema.sql")).execute(ds);
        var jdbc=new JdbcTemplate(ds);
        var tx=new TransactionTemplate(new DataSourceTransactionManager(ds));
        var store=new ContextStore(jdbc);
        var item=tx.execute(s->store.create(new ContextStore.Create("KNOWLEDGE","fixture","source","original")));
        var id=item.id();
        try{
            assertTrue(store.history(id).isEmpty());
            assertEquals(1,tx.execute(s->store.update(id,new ContextStore.Update("fixture","source","original",1))).revision());
            assertTrue(store.history(id).isEmpty());
            for(int i=1;i<=22;i++){
                int version=i;
                tx.execute(s->store.update(id,new ContextStore.Update("fixture","source","body "+version,version)));
            }
            assertEquals(20,store.history(id).size());
            assertEquals(22,store.history(id).getFirst().revision());
            assertEquals(3,store.history(id).getLast().revision());
            assertThrows(ResponseStatusException.class,()->store.revision(id,2));
            assertEquals("body 2",store.revision(id,3).content());
            assertThrows(ResponseStatusException.class,()->tx.execute(s->store.restore(id,new ContextStore.Restore(3,22))));
            assertEquals("body 22",store.get(id).content());
            var restored=tx.execute(s->store.restore(id,new ContextStore.Restore(3,23)));
            assertEquals(24,restored.revision());
            assertEquals("body 2",restored.content());
            assertEquals("body 2",jdbc.queryForObject("SELECT content FROM acx_context_chunks WHERE item_id=? AND chunk_index=0",String.class,id));
            assertEquals(23,store.history(id).getFirst().revision());
            assertThrows(ResponseStatusException.class,()->tx.execute(s->store.update(id,new ContextStore.Update(String.valueOf((char)0x200B),"source","valid",24))));
            assertEquals(24,store.get(id).revision());
        }finally{tx.executeWithoutResult(s->store.delete(id));}
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM acx_context_revisions WHERE item_id=?",Integer.class,id));
    }

    @Test void memoryLifecycleExcludesDisabledAndExpiredFromBothRetrievalPaths(){
        var ds=new DriverManagerDataSource(System.getenv("ACX_TEST_DB_URL"),System.getenv("ACX_TEST_DB_USER"),System.getenv("ACX_TEST_DB_PASSWORD"));
        new ResourceDatabasePopulator(new ClassPathResource("schema.sql")).execute(ds);
        var jdbc=new JdbcTemplate(ds);
        var tx=new TransactionTemplate(new DataSourceTransactionManager(ds));
        var store=new ContextStore(jdbc);
        var vectors=new VectorStore(jdbc);
        var lifecycle=new MemoryLifecycleService(jdbc);
        var text="lifecycle fixture "+UUID.randomUUID();
        var item=tx.execute(s->store.create(new ContextStore.Create("MEMORY","fixture","source",text)));
        var id=item.id();String fingerprint="c".repeat(64);
        try{
            assertEquals("ACTIVE",lifecycle.get(id).status());
            assertTrue(vectors.save(id,0,text,fingerprint,new double[]{1,0}));
            assertTrue(store.candidates(false,true).stream().anyMatch(h->h.id().equals(id)));
            assertTrue(vectors.current(fingerprint,2,false,true).stream().anyMatch(h->h.hit().id().equals(id)));
            assertEquals("DISABLED",tx.execute(s->lifecycle.update(id,new MemoryLifecycleService.Update(false,null,1))).status());
            assertFalse(store.candidates(false,true).stream().anyMatch(h->h.id().equals(id)));
            assertFalse(vectors.current(fingerprint,2,false,true).stream().anyMatch(h->h.hit().id().equals(id)));
            assertEquals(text,store.get(id).content());
            assertThrows(ResponseStatusException.class,()->tx.execute(s->lifecycle.update(id,new MemoryLifecycleService.Update(true,0,1))));
            assertEquals("ACTIVE",tx.execute(s->lifecycle.update(id,new MemoryLifecycleService.Update(true,7,2))).status());
            jdbc.update("UPDATE acx_context_items SET memory_expires_at=now()-interval '1 second' WHERE id=?",id);
            assertEquals("EXPIRED",lifecycle.get(id).status());
            assertFalse(store.candidates(false,true).stream().anyMatch(h->h.id().equals(id)));
            assertFalse(vectors.current(fingerprint,2,false,true).stream().anyMatch(h->h.hit().id().equals(id)));
            assertEquals("ACTIVE",tx.execute(s->lifecycle.update(id,new MemoryLifecycleService.Update(true,0,3))).status());
            assertTrue(vectors.current(fingerprint,2,false,true).stream().anyMatch(h->h.hit().id().equals(id)));
            assertEquals(1,store.get(id).revision());
        }finally{tx.executeWithoutResult(s->store.delete(id));}
    }

    @Test void experimentalBudgetActivationAndRollbackAreAtomicAndVersioned(){
        var ds=new DriverManagerDataSource(System.getenv("ACX_TEST_DB_URL"),System.getenv("ACX_TEST_DB_USER"),System.getenv("ACX_TEST_DB_PASSWORD"));
        new ResourceDatabasePopulator(new ClassPathResource("schema.sql")).execute(ds);
        var jdbc=new JdbcTemplate(ds);
        var tx=new TransactionTemplate(new DataSourceTransactionManager(ds));
        var policies=new cn.acx.cognitive.BudgetPolicyService(jdbc);
        var baseline=policies.current();
        var candidate=tx.execute(s->policies.create(new cn.acx.cognitive.BudgetPolicyService.Create("fixture",64,128,256)));
        try{
            assertThrows(ResponseStatusException.class,()->tx.execute(s->policies.activate(new cn.acx.cognitive.BudgetPolicyService.Switch(candidate.id(),baseline.revision(),false,"no consent"))));
            var active=tx.execute(s->policies.activate(new cn.acx.cognitive.BudgetPolicyService.Switch(candidate.id(),baseline.revision(),true,"experiment")));
            assertEquals(candidate.id(),active.activeId());assertEquals(64,policies.allocate("LOW").tokens());
            assertThrows(ResponseStatusException.class,()->tx.execute(s->policies.activate(new cn.acx.cognitive.BudgetPolicyService.Switch(null,baseline.revision(),false,"stale"))));
            var rolled=tx.execute(s->policies.activate(new cn.acx.cognitive.BudgetPolicyService.Switch(null,active.revision(),false,"rollback")));
            assertNull(rolled.activeId());assertEquals(512,policies.allocate("LOW").tokens());assertEquals(baseline.revision()+2,rolled.revision());
            assertEquals(rolled.revision(),policies.history().getFirst().revision());
        }finally{
            jdbc.update("UPDATE acx_budget_policy_state SET active_id=?,revision=? WHERE singleton=1",baseline.activeId(),baseline.revision());
            jdbc.update("DELETE FROM acx_budget_policy_events WHERE revision>?",baseline.revision());
            jdbc.update("DELETE FROM acx_budget_policies WHERE id=?",candidate.id());
        }
    }

    @Test void exactEvidenceScanUsesWholeDocumentAndHonorsKnowledgeAndMemoryScope(){
        var ds=new DriverManagerDataSource(System.getenv("ACX_TEST_DB_URL"),System.getenv("ACX_TEST_DB_USER"),System.getenv("ACX_TEST_DB_PASSWORD"));
        new ResourceDatabasePopulator(new ClassPathResource("schema.sql")).execute(ds);
        var jdbc=new JdbcTemplate(ds);var tx=new TransactionTemplate(new DataSourceTransactionManager(ds));
        var store=new ContextStore(jdbc);
        String subject="qaexact"+UUID.randomUUID().toString().replace("-","");
        String body="普通条款。".repeat(250)+subject+" 项目的质检复验期限为 41天，仅适用于试点。";
        var kb=tx.execute(s->store.create(new ContextStore.Create("KNOWLEDGE","generic title","test source",body)));
        var mem=tx.execute(s->store.create(new ContextStore.Create("MEMORY",subject,"test source","有时提供辅助信息。")));
        try{
            var onlyKnowledge=store.exactEvidenceCandidates(subject,true,false);
            assertEquals(1,onlyKnowledge.size());assertEquals(kb.id(),onlyKnowledge.getFirst().id());assertEquals(body,onlyKnowledge.getFirst().text());
            assertEquals(mem.id(),store.exactEvidenceCandidates(subject,false,true).getFirst().id());
            assertTrue(store.exactEvidenceCandidates(subject,false,false).isEmpty());
        }finally{jdbc.update("DELETE FROM acx_context_items WHERE id IN (?,?)",kb.id(),mem.id());}
    }
}
