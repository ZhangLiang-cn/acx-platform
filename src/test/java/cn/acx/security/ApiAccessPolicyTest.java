package cn.acx.security;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import static org.junit.jupiter.api.Assertions.*;

class ApiAccessPolicyTest {
    static final String ADMIN="a".repeat(40), MONITOR="b".repeat(40);
    @Test void credentialsAreDistinctAndOptional(){
        var p=new ApiAccessPolicy(ADMIN,MONITOR);
        assertEquals(ApiAccessPolicy.Role.ADMIN,p.authenticate(ADMIN));
        assertEquals(ApiAccessPolicy.Role.MONITOR,p.authenticate(MONITOR));
        assertEquals(ApiAccessPolicy.Role.NONE,p.authenticate("bad"));
        assertEquals(ApiAccessPolicy.Role.NONE,new ApiAccessPolicy(ADMIN,"").authenticate(MONITOR));
        assertThrows(IllegalArgumentException.class,()->new ApiAccessPolicy(ADMIN,ADMIN));
        assertThrows(IllegalArgumentException.class,()->new ApiAccessPolicy(ADMIN,"short"));
    }
    @Test void monitorAllowsOnlyCanonicalAggregateReads(){
        var p=new ApiAccessPolicy(ADMIN,MONITOR);
        String allowed="/api/v1/tasks/queue-summary";
        assertTrue(p.permitsMonitor("GET",allowed,allowed,""));
        String evolution="/api/v1/cognitive-evolution/overview";
        assertFalse(p.permitsMonitor("GET",evolution,evolution,""));
        assertEquals(9,p.monitorPaths().size());
        assertFalse(p.permitsMonitor("POST","/api/v1/cognitive-evolution/proposals","/api/v1/cognitive-evolution/proposals",""));
        assertFalse(p.permitsMonitor("POST","/api/v1/cognitive-evolution/observations/id/feedback","/api/v1/cognitive-evolution/observations/id/feedback",""));
        assertFalse(p.permitsMonitor("POST",allowed,allowed,""));
        assertFalse(p.permitsMonitor("GET",allowed,allowed+";x",""));
        assertFalse(p.permitsMonitor("GET",allowed,"/api/v1/tasks/%71ueue-summary",""));
        assertFalse(p.permitsMonitor("GET","/api/v1/tasks","/api/v1/tasks",""));
        assertFalse(p.permitsMonitor("GET","/api/v1/security/access-overview","/api/v1/security/access-overview",""));
    }
    @Test void filterEnforcesAllowlistBeforeController()throws Exception{
        var filter=new ApiKeyFilter(new ApiAccessPolicy(ADMIN,MONITOR));
        for(String path:java.util.List.of("/api/v1/tasks","/api/v1/models","/v1/chat/completions","/api/v1/tasks/dispatch-policy","/api/v1/security/access-overview")){
            var request=new MockHttpServletRequest("GET",path);
            request.setServletPath(path);request.addHeader("X-ACX-Key",MONITOR);
            var response=new MockHttpServletResponse();
            filter.doFilter(request,response,(r,s)->fail("Monitoring key reached forbidden controller"));
            assertEquals(403,response.getStatus());
        }
        String path="/api/v1/tasks/queue-summary";
        var request=new MockHttpServletRequest("GET",path);
        request.setServletPath(path);request.addHeader("Authorization","Bearer "+MONITOR);
        var response=new MockHttpServletResponse();
        var called=new java.util.concurrent.atomic.AtomicBoolean();
        filter.doFilter(request,response,(r,s)->called.set(true));
        assertTrue(called.get());assertEquals(200,response.getStatus());
        assertEquals("no-store",response.getHeader("Cache-Control"));
    }
}
