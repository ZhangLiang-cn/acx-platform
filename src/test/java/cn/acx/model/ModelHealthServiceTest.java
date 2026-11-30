package cn.acx.model;
import java.time.Instant;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class ModelHealthServiceTest {
    private ModelCapabilityService.Profile capability(String id,String tier){
        return new ModelCapabilityService.Profile(id,id,tier,"","fixture");
    }
    @Test void capabilityRoutingUsesLowestSufficientDeclaredTier(){
        Instant now=Instant.now();
        var candidates=List.of(profile("light","LOCAL","RESPONDED",100,now),profile("standard","CLOUD","RESPONDED",20,now),profile("advanced","CLOUD","RESPONDED",5,now));
        var tiers=List.of(capability("light","LIGHT"),capability("standard","STANDARD"),capability("advanced","ADVANCED"));
        assertEquals("light",ModelHealthService.selectByCapability(candidates,tiers,"LOW").orElseThrow().modelId());
        assertEquals("standard",ModelHealthService.selectByCapability(candidates,tiers,"MEDIUM").orElseThrow().modelId());
        assertEquals("advanced",ModelHealthService.selectByCapability(candidates,tiers,"HIGH").orElseThrow().modelId());
    }
    @Test void capabilityRoutingNeverDowngradesOrUsesUnclassifiedModels(){
        Instant now=Instant.now();
        var candidates=List.of(profile("light","LOCAL","RESPONDED",10,now),profile("unknown","CLOUD","RESPONDED",1,now),profile("stale","CLOUD","RESPONDED",2,now.minus(Duration.ofHours(25))));
        var tiers=List.of(capability("light","LIGHT"),capability("stale","ADVANCED"));
        assertTrue(ModelHealthService.selectByCapability(candidates,tiers,"HIGH").isEmpty());
        assertTrue(ModelHealthService.selectByCapability(candidates,List.of(),"LOW").isEmpty());
        assertThrows(org.springframework.web.server.ResponseStatusException.class,()->ModelHealthService.selectByCapability(candidates,tiers,"UNKNOWN"));
    }
    @Test void capabilityRoutingCanSelectHigherTierWhenMinimumUnavailable(){
        Instant now=Instant.now();
        var candidates=List.of(profile("light","LOCAL","FAILED",1,now),profile("slow","CLOUD","RESPONDED",100,now),profile("fast","CLOUD","RESPONDED",20,now));
        var tiers=List.of(capability("light","LIGHT"),capability("slow","STANDARD"),capability("fast","STANDARD"));
        assertEquals("fast",ModelHealthService.selectByCapability(candidates,tiers,"LOW").orElseThrow().modelId());
    }

    private ModelPriceService.Price price(String id,String currency,String input,String output){
        return new ModelPriceService.Price(id,id,currency,new java.math.BigDecimal(input),new java.math.BigDecimal(output),"fixture");
    }
    @Test void costRoutingExcludesUnpricedWrongCurrencyAndStaleModels(){
        Instant now=Instant.now();
        var profiles=List.of(profile("unpriced","LOCAL","RESPONDED",1,now),profile("usd","CLOUD","RESPONDED",2,now),
            profile("stale","CLOUD","RESPONDED",3,now.minus(Duration.ofHours(25))),profile("cheap","CLOUD","RESPONDED",90,now),
            profile("expensive","LOCAL","RESPONDED",10,now));
        var prices=List.of(price("usd","USD","0","0"),price("stale","CNY","0","0"),price("cheap","CNY","1","2"),price("expensive","CNY","3","4"));
        assertEquals("cheap",ModelHealthService.selectLowestCost(profiles,prices,"CNY",1000,500).orElseThrow().modelId());
        assertTrue(ModelHealthService.selectLowestCost(profiles,List.of(),"CNY",1000,500).isEmpty());
    }
    @Test void outputBudgetChangesCostRanking(){
        Instant now=Instant.now();
        var profiles=List.of(profile("a","CLOUD","RESPONDED",10,now),profile("b","LOCAL","RESPONDED",20,now));
        var prices=List.of(price("a","CNY","1","10"),price("b","CNY","3","1"));
        assertEquals("a",ModelHealthService.selectLowestCost(profiles,prices,"CNY",1000,100).orElseThrow().modelId());
        assertEquals("b",ModelHealthService.selectLowestCost(profiles,prices,"CNY",1000,1000).orElseThrow().modelId());
    }
    @Test void equalCostUsesMeasuredLatency(){
        Instant now=Instant.now();
        var profiles=List.of(profile("a","CLOUD","RESPONDED",100,now),profile("b","LOCAL","RESPONDED",20,now));
        assertEquals("b",ModelHealthService.selectLowestCost(profiles,List.of(price("a","CNY","1","1"),price("b","CNY","1","1")),"CNY",1000,500).orElseThrow().modelId());
    }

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
        org.mockito.Mockito.when(gateway.generateForConfiguration(org.mockito.ArgumentMatchers.eq("custom-model"),org.mockito.ArgumentMatchers.any(),org.mockito.ArgumentMatchers.anyList(),org.mockito.ArgumentMatchers.eq(32)))
            .thenReturn(new ModelGateway.Answer("OK",3L,2L,1L,"stop",5));
        var service=new ModelHealthService(gateway,jdbc);
        var error=assertThrows(org.springframework.web.server.ResponseStatusException.class,()->service.probe("custom-model"));
        assertEquals(org.springframework.http.HttpStatus.CONFLICT,error.getStatusCode());
        org.mockito.Mockito.verifyNoInteractions(jdbc);
    }
    @Test void incompleteProbeCannotEnterHealthyRoutingPool(){
        var gateway=org.mockito.Mockito.mock(ModelGateway.class);
        var jdbc=org.mockito.Mockito.mock(org.springframework.jdbc.core.JdbcTemplate.class);
        var identity=new Object();
        org.mockito.Mockito.when(gateway.modelName("local")).thenReturn("model");
        org.mockito.Mockito.when(gateway.configurationIdentity("local")).thenReturn(identity);
        org.mockito.Mockito.when(gateway.generateForConfiguration(org.mockito.ArgumentMatchers.eq("local"),org.mockito.ArgumentMatchers.any(),org.mockito.ArgumentMatchers.anyList(),org.mockito.ArgumentMatchers.eq(32)))
            .thenReturn(new ModelGateway.Answer("",3L,2L,1L,"stop",5),new ModelGateway.Answer("partial",3L,2L,1L,"length",5));
        var service=new ModelHealthService(gateway,jdbc);
        for(int i=0;i<2;i++){
            var error=assertThrows(org.springframework.web.server.ResponseStatusException.class,()->service.probe("local"));
            assertEquals(502,error.getStatusCode().value());
        }
        org.mockito.Mockito.verify(jdbc,org.mockito.Mockito.times(2)).update(org.mockito.ArgumentMatchers.anyString(),org.mockito.ArgumentMatchers.eq("local"),org.mockito.ArgumentMatchers.eq("model"),org.mockito.ArgumentMatchers.eq("FAILED"),org.mockito.ArgumentMatchers.isNull(),org.mockito.ArgumentMatchers.anyString());
    }

    @Test void duplicateProbeIsRejectedAndSlotReleased(){
        var gateway=org.mockito.Mockito.mock(ModelGateway.class);
        var jdbc=org.mockito.Mockito.mock(org.springframework.jdbc.core.JdbcTemplate.class);
        var identity=new Object();
        org.mockito.Mockito.when(gateway.modelName("local")).thenReturn("model");
        org.mockito.Mockito.when(gateway.configurationIdentity("local")).thenReturn(identity);
        var service=new ModelHealthService(gateway,jdbc);
        org.mockito.Mockito.when(gateway.generateForConfiguration(org.mockito.ArgumentMatchers.eq("local"),org.mockito.ArgumentMatchers.same(identity),org.mockito.ArgumentMatchers.anyList(),org.mockito.ArgumentMatchers.eq(32)))
            .thenAnswer(invocation->{
                var rejected=assertThrows(org.springframework.web.server.ResponseStatusException.class,()->service.probe("local"));
                assertEquals(429,rejected.getStatusCode().value());
                return new ModelGateway.Answer("OK",3L,2L,1L,"stop",5);
            });
        assertEquals("RESPONDED",service.probe("local").get("state"));
        assertEquals("RESPONDED",service.probe("local").get("state"));
        org.mockito.Mockito.verify(gateway,org.mockito.Mockito.times(2)).generateForConfiguration(org.mockito.ArgumentMatchers.eq("local"),org.mockito.ArgumentMatchers.same(identity),org.mockito.ArgumentMatchers.anyList(),org.mockito.ArgumentMatchers.eq(32));
    }
    @Test void coolingDownModelsNeverWinAutomaticRoutes(){
        var now=Instant.now();
        var candidates=List.of(profile("local","LOCAL","COOLDOWN",1,now),profile("cloud","CLOUD","RESPONDED",20,now));
        var tiers=List.of(capability("local","LIGHT"),capability("cloud","STANDARD"));
        assertEquals("cloud",ModelHealthService.select(candidates,"LOCAL_FIRST").orElseThrow().modelId());
        assertTrue(ModelHealthService.select(candidates,"LOCAL_ONLY").isEmpty());
        assertEquals("cloud",ModelHealthService.selectByCapability(candidates,tiers,"LOW").orElseThrow().modelId());
        assertEquals("cloud",ModelHealthService.selectLowestCost(candidates,List.of(price("local","CNY","0","0"),price("cloud","CNY","1","1")),"CNY",100,100).orElseThrow().modelId());
    }
}
