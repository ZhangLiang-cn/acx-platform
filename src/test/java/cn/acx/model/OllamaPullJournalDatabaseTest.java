package cn.acx.model;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named="ACX_TEST_DB_URL",matches=".+")
class OllamaPullJournalDatabaseTest {
 @Test void persistsIntentAndTerminalEvidenceAndRejectsOtherOwner(){
    var ds=new DriverManagerDataSource(System.getenv("ACX_TEST_DB_URL"),System.getenv("ACX_TEST_DB_USER"),System.getenv("ACX_TEST_DB_PASSWORD"));
    new ResourceDatabasePopulator(new ClassPathResource("schema.sql")).execute(ds);
    var jdbc=new JdbcTemplate(ds);
    var journal=new OllamaPullJournal(jdbc);
    var owner=UUID.randomUUID();
    String id=UUID.randomUUID().toString();
    var job=new OllamaService.PullJob(id,"fixture:latest");
    try{
      journal.create(owner,job.view());
      var restarted=new OllamaPullJournal(jdbc);
      assertEquals("INTERRUPTED",restarted.find(id).orElseThrow().state());
      assertTrue(restarted.recent().stream().anyMatch(x->x.id().equals(id)));
      job.accept(tools.jackson.databind.json.JsonMapper.builder().build().readTree("{\"status\":\"success\"}"));
      assertThrows(IllegalStateException.class,()->restarted.finish(UUID.randomUUID(),job.view()));
      restarted.finish(owner,job.view());
      assertEquals("SUCCEEDED",new OllamaPullJournal(jdbc).find(id).orElseThrow().state());
      assertThrows(IllegalStateException.class,()->restarted.finish(owner,job.view()));
      assertTrue(journal.find("invalid").isEmpty());
    }finally{jdbc.update("DELETE FROM acx_ollama_pulls WHERE id=?",UUID.fromString(id));}
 }
}
