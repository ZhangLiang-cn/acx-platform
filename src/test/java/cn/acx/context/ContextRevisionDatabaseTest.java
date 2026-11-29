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
}
