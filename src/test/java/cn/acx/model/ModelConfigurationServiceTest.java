package cn.acx.model;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class ModelConfigurationServiceTest {
    @Test void bundledRegistrationRequiresInstalledModelAndIsIdempotent(){
        var jdbc=mock(JdbcTemplate.class);
        var gateway=mock(ModelGateway.class);
        var ollama=mock(OllamaService.class);
        var cfg=new ModelConfigurationService(jdbc,gateway,Base64.getEncoder().encodeToString(new byte[32]),"http://ollama:11434/v1");
        when(ollama.status()).thenReturn(new OllamaService.RuntimeStatus(false,null,List.of(),"offline"));
        assertEquals(503,assertThrows(ResponseStatusException.class,()->cfg.registerBundled(ollama,"qwen")).getStatusCode().value());
        when(ollama.status()).thenReturn(new OllamaService.RuntimeStatus(true,"fixture",List.of(),null));
        assertEquals(404,assertThrows(ResponseStatusException.class,()->cfg.registerBundled(ollama,"qwen")).getStatusCode().value());
        verifyNoInteractions(jdbc);
        when(ollama.status()).thenReturn(new OllamaService.RuntimeStatus(true,"fixture",List.of(new OllamaService.InstalledModel("qwen:latest",1,null,null,null,null)),null));
        when(gateway.list()).thenReturn(List.of());
        when(jdbc.queryForObject("SELECT count(*) FROM acx_custom_models",Long.class)).thenReturn(0L);
        var created=cfg.registerBundled(ollama,"qwen");
        assertTrue(created.created());assertEquals("qwen:latest",created.model());
        when(gateway.list()).thenReturn(List.of(new ModelGateway.ModelView(created.id(),"qwen:latest","LOCAL","CONFIGURED")));
        var repeated=cfg.registerBundled(ollama,"qwen");
        assertFalse(repeated.created());assertEquals(created.id(),repeated.id());
        verify(jdbc,times(1)).update(eq("INSERT INTO acx_custom_models(id,name,url,encrypted_key) VALUES (?,?,?,?)"),eq(created.id()),eq("qwen:latest"),eq("http://ollama:11434/v1"),anyString());
    }
    @Test void protectsPersistedRegistrationEvenWhenNotRestored(){
        var jdbc=mock(JdbcTemplate.class);
        var gateway=mock(ModelGateway.class);
        var ollama=mock(OllamaService.class);
        var cfg=new ModelConfigurationService(jdbc,gateway,"","");
        when(gateway.withLocalMaintenance(any())).thenAnswer(invocation->((java.util.function.Supplier<?>)invocation.getArgument(0)).get());
        when(gateway.list()).thenReturn(List.of());
        when(jdbc.queryForList("SELECT name FROM acx_custom_models WHERE url=?",String.class,"http://ollama:11434/v1")).thenReturn(List.of("qwen"));
        assertEquals(409,assertThrows(ResponseStatusException.class,()->cfg.deleteBundledFile(ollama,"qwen:latest")).getStatusCode().value());
        verifyNoInteractions(ollama);
        when(jdbc.queryForList("SELECT name FROM acx_custom_models WHERE url=?",String.class,"http://ollama:11434/v1")).thenReturn(List.of());
        cfg.deleteBundledFile(ollama,"qwen:latest");
        verify(ollama).deleteModel("qwen:latest");
    }
    @Test void encryptsCredentialAndRestoresWithoutReturningSecret(){
        var jdbc=mock(JdbcTemplate.class);
        var gateway=mock(ModelGateway.class);
        String key=Base64.getEncoder().encodeToString(new byte[32]);
        var cfg=new ModelConfigurationService(jdbc,gateway,key,"https://example.com/v1");
        when(jdbc.queryForObject("SELECT count(*) FROM acx_custom_models",Long.class)).thenReturn(0L);
        var row=new AtomicReference<Map<String,Object>>();
        when(jdbc.update(eq("INSERT INTO acx_custom_models(id,name,url,encrypted_key) VALUES (?,?,?,?)"),
            anyString(),anyString(),anyString(),anyString())).thenAnswer(c->{
            row.set(Map.of("id",c.getArgument(1),"name",c.getArgument(2),"url",c.getArgument(3),"encrypted_key",c.getArgument(4)));return 1;
        });
        String id=cfg.create(new ModelConfigurationService.Create("model","https://example.com/v1","test-secret"));
        assertNotEquals("test-secret",row.get().get("encrypted_key"));
        assertFalse(cfg.options().toString().contains("test-secret"));
        when(jdbc.queryForList("SELECT id,name,url,encrypted_key FROM acx_custom_models")).thenReturn(List.of(row.get()));
        cfg.restore();
        verify(gateway,times(2)).registerConfigured(id,"model","https://example.com/v1","test-secret","CLOUD");
    }
    @Test void rejectsUnknownEndpointsAndPlaintextLocalSecrets(){
        var cfg=new ModelConfigurationService(mock(JdbcTemplate.class),mock(ModelGateway.class),
            Base64.getEncoder().encodeToString(new byte[32]),"http://localhost:11434/v1");
        assertThrows(ResponseStatusException.class,()->cfg.create(new ModelConfigurationService.Create("m","http://169.254.169.254","")));
        assertThrows(ResponseStatusException.class,()->cfg.create(new ModelConfigurationService.Create("m","http://localhost:11434/v1","secret")));
    }
    @Test void rotationEncryptsNewCredentialAndClearsProbe(){
        var jdbc=mock(JdbcTemplate.class);
        var gateway=mock(ModelGateway.class);
        var cfg=new ModelConfigurationService(jdbc,gateway,Base64.getEncoder().encodeToString(new byte[32]),"https://example.com/v1");
        String id="custom-fixture";
        when(jdbc.queryForList("SELECT name,url FROM acx_custom_models WHERE id=?",id)).thenReturn(List.of(Map.of("name","model","url","https://example.com/v1")));
        when(jdbc.update(eq("UPDATE acx_custom_models SET encrypted_key=? WHERE id=?"),anyString(),eq(id))).thenReturn(1);
        cfg.updateCredential(id,new ModelConfigurationService.CredentialUpdate("new-secret"));
        var encrypted=org.mockito.ArgumentCaptor.forClass(String.class);
        verify(jdbc).update(eq("UPDATE acx_custom_models SET encrypted_key=? WHERE id=?"),encrypted.capture(),eq(id));
        assertNotEquals("new-secret",encrypted.getValue());
        verify(jdbc).update("DELETE FROM acx_model_probes WHERE model_id=?",id);
        verify(gateway).registerConfigured(id,"model","https://example.com/v1","new-secret","CLOUD");
    }
    @Test void rotationRejectsLocalPlaintextCredentials(){
        var jdbc=mock(JdbcTemplate.class);
        var gateway=mock(ModelGateway.class);
        var cfg=new ModelConfigurationService(jdbc,gateway,Base64.getEncoder().encodeToString(new byte[32]),"http://localhost:11434/v1");
        when(jdbc.queryForList("SELECT name,url FROM acx_custom_models WHERE id=?","custom-local")).thenReturn(List.of(Map.of("name","model","url","http://localhost:11434/v1")));
        assertThrows(ResponseStatusException.class,()->cfg.updateCredential("custom-local",new ModelConfigurationService.CredentialUpdate("secret")));
        verifyNoInteractions(gateway);
    }
    @Test void editReplacesEndpointAndCredentialWithoutChangingId(){
        var jdbc=mock(JdbcTemplate.class);
        var gateway=mock(ModelGateway.class);
        var cfg=new ModelConfigurationService(jdbc,gateway,Base64.getEncoder().encodeToString(new byte[32]),"https://example.com/v1,https://example.org/v1");
        String id="custom-fixture";
        when(jdbc.queryForList("SELECT name,url FROM acx_custom_models WHERE id=?",id)).thenReturn(List.of(Map.of("name","old","url","https://example.com/v1")));
        var detail=cfg.detail(id);
        assertEquals("https://example.com/v1",detail.url());
        assertEquals("CLOUD",detail.type());
        assertEquals(4,detail.getClass().getRecordComponents().length);
        when(jdbc.update(eq("UPDATE acx_custom_models SET name=?,url=?,encrypted_key=? WHERE id=?"),eq("new"),eq("https://example.org/v1"),anyString(),eq(id))).thenReturn(1);
        cfg.edit(id,new ModelConfigurationService.Create("new","https://example.org/v1","replacement"));
        var encrypted=org.mockito.ArgumentCaptor.forClass(String.class);
        verify(jdbc).update(eq("UPDATE acx_custom_models SET name=?,url=?,encrypted_key=? WHERE id=?"),eq("new"),eq("https://example.org/v1"),encrypted.capture(),eq(id));
        assertNotEquals("replacement",encrypted.getValue());
        verify(jdbc).update("DELETE FROM acx_model_probes WHERE model_id=?",id);
        verify(gateway).registerConfigured(id,"new","https://example.org/v1","replacement","CLOUD");
    }
    @Test void editRejectsUntrustedEndpointBeforeWriting(){
        var jdbc=mock(JdbcTemplate.class);
        var gateway=mock(ModelGateway.class);
        var cfg=new ModelConfigurationService(jdbc,gateway,Base64.getEncoder().encodeToString(new byte[32]),"https://example.com/v1");
        when(jdbc.queryForList("SELECT name,url FROM acx_custom_models WHERE id=?","custom-fixture")).thenReturn(List.of(Map.of("name","old","url","https://example.com/v1")));
        assertThrows(ResponseStatusException.class,()->cfg.edit("custom-fixture",new ModelConfigurationService.Create("new","https://untrusted.example/v1","secret")));
        verify(jdbc).queryForList("SELECT name,url FROM acx_custom_models WHERE id=?","custom-fixture");
        verifyNoMoreInteractions(jdbc);
        verifyNoInteractions(gateway);
    }
    @Test void cloudModelsRequireApiKeyButLocalOllamaDoesNot(){
        var jdbc=mock(JdbcTemplate.class);
        var gateway=mock(ModelGateway.class);
        var cfg=new ModelConfigurationService(jdbc,gateway,Base64.getEncoder().encodeToString(new byte[32]),
            "https://api.example.com/v1,http://ollama:11434/v1");
        assertThrows(ResponseStatusException.class,()->cfg.create(new ModelConfigurationService.Create("cloud","https://api.example.com/v1","")));
        verifyNoInteractions(jdbc,gateway);
        when(jdbc.queryForObject("SELECT count(*) FROM acx_custom_models",Long.class)).thenReturn(0L);
        when(jdbc.update(anyString(),any(),any(),any(),any())).thenReturn(1);
        assertDoesNotThrow(()->cfg.create(new ModelConfigurationService.Create("qwen3:4b","http://ollama:11434/v1","")));
    }

}
