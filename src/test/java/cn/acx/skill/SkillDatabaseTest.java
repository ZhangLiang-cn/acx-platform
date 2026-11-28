package cn.acx.skill;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.core.io.ClassPathResource;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named="ACX_TEST_DB_URL",matches=".+")
class SkillDatabaseTest {
    @Test void lifecyclePersistsAcrossRegistryInstances(){
        var ds=new DriverManagerDataSource(System.getenv("ACX_TEST_DB_URL"),System.getenv("ACX_TEST_DB_USER"),System.getenv("ACX_TEST_DB_PASSWORD"));
        new ResourceDatabasePopulator(new ClassPathResource("schema.sql")).execute(ds);
        var jdbc=new JdbcTemplate(ds);
        var registry=new SkillRegistry(jdbc);
        String id="test-"+UUID.randomUUID();
        try {
            registry.install(new SkillRegistry.Install(id,"Fixture","unique-keyword","original"));
            registry.enable(id,true);
            assertThrows(ResponseStatusException.class,()->registry.remove(id));
            var updated=registry.edit(id,new SkillRegistry.Edit("Updated","unique-keyword","revised"));
            assertFalse(updated.enabled());
            var restored=new SkillRegistry(jdbc);
            assertFalse(restored.list().stream().filter(s->s.id().equals(id)).findFirst().orElseThrow().enabled());
            assertThrows(ResponseStatusException.class,()->restored.select("unique-keyword",java.util.List.of(id)));
            restored.enable(id,true);
            assertEquals("revised",restored.select("unique-keyword",java.util.List.of(id)).getFirst().instructions());
            restored.enable(id,false);
            restored.remove(id);
            assertTrue(restored.list().stream().noneMatch(s->s.id().equals(id)));
        } finally {jdbc.update("DELETE FROM acx_skills WHERE id=?",id);}
    }
}
