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
}
