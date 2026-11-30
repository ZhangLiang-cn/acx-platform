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
    @Test void schemaInitializationDoesNotRestoreDeletedBuiltin(){
        var ds=new DriverManagerDataSource(System.getenv("ACX_TEST_DB_URL"),System.getenv("ACX_TEST_DB_USER"),System.getenv("ACX_TEST_DB_PASSWORD"));
        var populator=new ResourceDatabasePopulator(new ClassPathResource("schema.sql"));
        populator.execute(ds);
        var jdbc=new JdbcTemplate(ds);
        var original=new SkillRegistry(jdbc).list().stream().filter(s->s.id().equals("software-review")).findFirst();
        try {
            jdbc.update("DELETE FROM acx_skills WHERE id=?","software-review");
            populator.execute(ds);
            assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM acx_skills WHERE id=?",Integer.class,"software-review"));
        } finally {
            original.ifPresent(s->jdbc.update("INSERT INTO acx_skills(id,name,description,instructions,enabled) VALUES (?,?,?,?,?) ON CONFLICT(id) DO NOTHING",s.id(),s.name(),s.description(),s.instructions(),s.enabled()));
        }
    }
}
