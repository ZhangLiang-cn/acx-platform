package cn.acx.mcp;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named="ACX_TEST_DB_URL",matches=".+")
class McpRuntimeGateDatabaseTest {
    @Test void persistsPauseResumeAndRejectsStaleRevision(){
        var ds=new DriverManagerDataSource(System.getenv("ACX_TEST_DB_URL"),System.getenv("ACX_TEST_DB_USER"),System.getenv("ACX_TEST_DB_PASSWORD"));
        new ResourceDatabasePopulator(new ClassPathResource("schema.sql")).execute(ds);
        var jdbc=new JdbcTemplate(ds);var tx=new TransactionTemplate(new DataSourceTransactionManager(ds));
        var gate=new McpRuntimeGate(jdbc,tx);
        var initial=gate.state();
        try{
            var paused=gate.change(new McpRuntimeGate.Change(true,initial.revision(),true,"test pause"));
            assertTrue(paused.paused());
            assertEquals(initial.revision()+1,paused.revision());
            var restored=new McpRuntimeGate(jdbc,tx);
            assertEquals(paused,restored.state());
            assertEquals(423,assertThrows(ResponseStatusException.class,restored::requireOpen).getStatusCode().value());
            assertEquals(409,assertThrows(ResponseStatusException.class,()->restored.change(new McpRuntimeGate.Change(false,initial.revision(),true,"stale"))).getStatusCode().value());
            assertEquals(400,assertThrows(ResponseStatusException.class,()->restored.change(new McpRuntimeGate.Change(false,paused.revision(),false,"unconfirmed"))).getStatusCode().value());
            assertEquals(paused,restored.change(new McpRuntimeGate.Change(true,paused.revision(),true,"no-op")));
            var resumed=restored.change(new McpRuntimeGate.Change(false,paused.revision(),true,"test resume"));
            assertFalse(resumed.paused());assertDoesNotThrow(restored::requireOpen);
            assertEquals(resumed.revision(),restored.history().getFirst().revision());
        }finally{
            jdbc.update("DELETE FROM acx_mcp_runtime_events WHERE revision>?",initial.revision());
            jdbc.update("UPDATE acx_mcp_runtime_policy SET paused=?,revision=? WHERE singleton=1",initial.paused(),initial.revision());
        }
    }
}
