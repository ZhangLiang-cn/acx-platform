package cn.acx.model;
import java.time.Instant;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class ModelHealthServiceTest {
    @Test void routingPoliciesRespectLocalOnlyAndLatency(){
        Instant now=Instant.now();
        var cloud=profile("cloud","CLOUD","RESPONDED",10,now);
        var local=profile("local","LOCAL","RESPONDED",100,now);
        assertEquals("cloud",ModelHealthService.select(List.of(cloud,local),"LOW_LATENCY").orElseThrow().modelId());
        assertEquals("local",ModelHealthService.select(List.of(cloud,local),"LOCAL_ONLY").orElseThrow().modelId());
        assertTrue(ModelHealthService.select(List.of(cloud),"LOCAL_ONLY").isEmpty());
    }
    @Test void invalidProbeMetadataCannotWinRouting(){
        Instant now=Instant.now();
        var valid=profile("valid","LOCAL","RESPONDED",100,now);
        assertEquals("valid",ModelHealthService.select(List.of(valid,profile("future","LOCAL","RESPONDED",1,now.plusSeconds(60)),profile("negative","LOCAL","RESPONDED",-1,now)),"LOW_LATENCY").orElseThrow().modelId());
        assertThrows(org.springframework.web.server.ResponseStatusException.class,()->ModelHealthService.select(List.of(valid),"INVALID"));
    }

    private ModelHealthService.Profile profile(String id,String type,String state,long latency,Instant date){
        return new ModelHealthService.Profile(id,id,type,state,latency,date,null);
    }
    @Test void favorsResponsiveLocalModelAndIgnoresFailedOrStaleModels(){
        Instant now=Instant.now();
        var selected=ModelHealthService.select(List.of(profile("cloud","CLOUD","RESPONDED",1,now),
          profile("broken","LOCAL","FAILED",0,now),
          profile("stale","LOCAL","RESPONDED",0,now.minus(Duration.ofHours(25))),
          profile("local","LOCAL","RESPONDED",50,now)));
        assertEquals("local",selected.orElseThrow().modelId());
    }
    @Test void noSuccessfulProbeMeansNoAutomaticRoute(){
        assertTrue(ModelHealthService.select(List.of(profile("failed","LOCAL","FAILED",1,Instant.now()))).isEmpty());
    }
    @Test void configurationChangedDuringProbeDiscardsOldResult(){
        var gateway=org.mockito.Mockito.mock(ModelGateway.class);
        var jdbc=org.mockito.Mockito.mock(org.springframework.jdbc.core.JdbcTemplate.class);
        org.mockito.Mockito.when(gateway.modelName("custom-model")).thenReturn("model");
        org.mockito.Mockito.when(gateway.configurationIdentity("custom-model")).thenReturn(new Object(),new Object());
        org.mockito.Mockito.when(gateway.generate(org.mockito.ArgumentMatchers.eq("custom-model"),org.mockito.ArgumentMatchers.anyList(),org.mockito.ArgumentMatchers.eq(32)))
            .thenReturn(new ModelGateway.Answer("OK",3L,2L,1L,"stop",5));
        var service=new ModelHealthService(gateway,jdbc);
        var error=assertThrows(org.springframework.web.server.ResponseStatusException.class,()->service.probe("custom-model"));
        assertEquals(org.springframework.http.HttpStatus.CONFLICT,error.getStatusCode());
        org.mockito.Mockito.verifyNoInteractions(jdbc);
    }
}
