package cn.acx.model;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.*;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;

class ModelGatewayTest {
    private HttpServer server;
    private ModelGateway gateway;
    private final AtomicReference<String> received = new AtomicReference<>();
    private volatile int status = 200;
    private String contentType="application/json";
    private final java.util.concurrent.CountDownLatch entered=new java.util.concurrent.CountDownLatch(1);
    private final java.util.concurrent.CountDownLatch release=new java.util.concurrent.CountDownLatch(1);
    private volatile boolean holdResponse;
    private String response = """
        {"choices":[{"message":{"content":"391"},"finish_reason":"stop"}],
        "usage":{"prompt_tokens":12,"completion_tokens":2,"total_tokens":14}}
        """;

    @BeforeEach void start() throws Exception {
        server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/v1/chat/completions", exchange -> {
            try {
                received.set(new String(exchange.getRequestBody().readAllBytes(),StandardCharsets.UTF_8));
                if(holdResponse){
                    entered.countDown();
                    try{if(!release.await(10,java.util.concurrent.TimeUnit.SECONDS))throw new java.io.IOException("Fixture timeout");}
                    catch(InterruptedException e){Thread.currentThread().interrupt();throw new java.io.IOException(e);}
                }
                byte[] bytes=response.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type",contentType);
                exchange.sendResponseHeaders(status,bytes.length);
                exchange.getResponseBody().write(bytes);
            } finally { exchange.close(); }
        });
        server.start();
        gateway=new ModelGateway("","","","http://127.0.0.1:"+server.getAddress().getPort()+"/v1","fixture-model","");
    }
    @AfterEach void stop(){release.countDown();server.stop(0);}

    @Test void maintenanceCannotOverlapLocalInferenceAndReturnsSlotsOnFailure() throws Exception {
        holdResponse=true;
        var pool=java.util.concurrent.Executors.newSingleThreadExecutor();
        try{
            var pending=pool.submit(()->gateway.generate("local",List.of(ModelGateway.message("user","test")),32));
            assertTrue(entered.await(5,java.util.concurrent.TimeUnit.SECONDS));
            assertEquals(1,gateway.localRuntime().inferenceSlots());
            assertFalse(gateway.localRuntime().maintenanceActive());
            var rejected=assertThrows(ResponseStatusException.class,()->gateway.withLocalMaintenance(()->fail("maintenance must not execute")));
            assertEquals(409,rejected.getStatusCode().value());
            release.countDown();
            assertEquals("391",pending.get(5,java.util.concurrent.TimeUnit.SECONDS).content());
            gateway.withLocalMaintenance(()->{
                assertTrue(gateway.localRuntime().maintenanceActive());
                assertEquals(0,gateway.localRuntime().inferenceSlots());
                assertEquals(1,gateway.localRuntime().maintenanceSlots());
                var e=assertThrows(ResponseStatusException.class,()->gateway.generate("local",List.of(ModelGateway.message("user","test")),32));
                assertEquals(429,e.getStatusCode().value());
                return null;
            });
            assertThrows(IllegalStateException.class,()->gateway.withLocalMaintenance(()->{throw new IllegalStateException("fixture");}));
            assertEquals(0,gateway.localRuntime().activeRequests());
            assertFalse(gateway.localRuntime().maintenanceActive());
            assertEquals("391",gateway.generate("local",List.of(ModelGateway.message("user","test")),32).content());
        }finally{release.countDown();pool.shutdownNow();}
    }
    @Test void sendsActualHttpRequestAndUsesReturnedUsage(){
        var answer=gateway.generate("local",List.of(ModelGateway.message("user","17*23")),512);
        assertEquals("391",answer.content());
        assertEquals(14L,answer.tokens());
        assertEquals(12L,answer.promptTokens());
        assertEquals("stop",answer.finishReason());
        assertTrue(received.get().contains("fixture-model"));
        assertTrue(received.get().contains("17*23"));
        var metric=gateway.performance().groups().getFirst();
        assertEquals(1,metric.count());assertEquals(1,metric.succeeded());assertNotNull(metric.p95Ms());
        assertEquals(1,metric.throughputSamples());assertNotNull(metric.outputTokensPerSecond());
    }
    @Test void missingUsageRemainsUnknown(){
        response="{\"choices\":[{\"message\":{\"content\":\"OK\"}}]}";
        assertNull(gateway.generate("local",List.of(ModelGateway.message("user","test")),32).tokens());
    }
    @Test void derivesTotalOnlyWhenBothCountersAreValidAndTotalAbsent(){
        response="""
            {"choices":[{"message":{"content":"OK"}}],"usage":{"prompt_tokens":12,"completion_tokens":3}}
            """;
        assertEquals(15L,gateway.generate("local",List.of(ModelGateway.message("user","test")),32).tokens());
        response="""
            {"choices":[{"message":{"content":"OK"}}],"usage":{"prompt_tokens":12,"completion_tokens":3,"total_tokens":-1}}
            """;
        assertNull(gateway.generate("local",List.of(ModelGateway.message("user","test")),32).tokens());
    }
    @Test void rejectsFractionalAndOverflowingCounters(){
        assertNull(ModelGateway.number(new java.math.BigDecimal("1.5")));
        assertNull(ModelGateway.number(new java.math.BigDecimal("-0.1")));
        assertNull(ModelGateway.number(new java.math.BigInteger("9223372036854775808")));
        assertEquals(0L,ModelGateway.number(0));
        assertEquals(12L,ModelGateway.number(new java.math.BigDecimal("12.0")));
        response="""
            {"choices":[{"message":{"content":"OK"}}],"usage":{"prompt_tokens":9223372036854775807,"completion_tokens":1}}
            """;
        assertNull(gateway.generate("local",List.of(ModelGateway.message("user","test")),32).tokens());
    }
    @Test void reportsPaymentFailureWithoutExposingProviderBody(){
        status=402;response="{\"error\":\"private supplier details\"}";
        var e=assertThrows(ResponseStatusException.class,()->gateway.generate("local",List.of(ModelGateway.message("user","test")),32));
        assertEquals(502,e.getStatusCode().value());
        assertEquals(1,gateway.performance().groups().getFirst().failed());
        assertTrue(e.getReason().contains("402"));
        assertFalse(e.getReason().contains("private supplier details"));
    }
    @Test void doesNotTreatConfiguredModelAsHealthy(){
        assertEquals("CONFIGURED",gateway.list().getFirst().state());
        assertNull(received.get());
    }

    @Test void rejectsNegativeUsageWithoutInventingZero(){
        response="{\"choices\":[{\"message\":{\"content\":\"OK\"}}],\"usage\":{\"total_tokens\":-1,\"prompt_tokens\":-2,\"completion_tokens\":0}}";
        var answer=gateway.generate("local",List.of(ModelGateway.message("user","test")),32);
        assertNull(answer.tokens());
        assertNull(answer.promptTokens());
        assertEquals(0L,answer.completionTokens());
    }
    @Test void mapsProviderFailuresAndReleasesConcurrencySlot(){
        int[] statuses={400,401,403,404,408,422,429,500,502,503,504};
        String[] reasons={"请求参数","API Key","权限不足","不存在","超时","请求参数","限流","服务暂时异常","服务暂时异常","服务暂时异常","超时"};
        String original=response;
        for(int i=0;i<statuses.length;i++){
            status=statuses[i];response="{\"error\":\"private supplier details\"}";
            var e=assertThrows(ResponseStatusException.class,()->gateway.generate("local",List.of(ModelGateway.message("user","test")),32));
            assertEquals(502,e.getStatusCode().value());
            assertTrue(e.getReason().contains(reasons[i]),e.getReason());
            assertFalse(e.getReason().contains("private supplier details"));
        }
        status=200;response=original;
        assertEquals("391",gateway.generate("local",List.of(ModelGateway.message("user","test")),32).content());
    }
    @Test void rejectsPlaintextLocalCredentials(){
        assertThrows(IllegalArgumentException.class,()->new ModelGateway("","","","http://127.0.0.1:8080/v1","local-model","secret"));
        assertDoesNotThrow(()->new ModelGateway("","","","http://127.0.0.1:8080/v1","local-model",""));
        assertDoesNotThrow(()->new ModelGateway("","","","https://localhost:8443/v1","local-model","secret"));
    }
    @Test void checkedDispatchRejectsChangedNameWithoutSendingRequest(){
        var messages=List.of(ModelGateway.message("user","test"));
        var error=assertThrows(ResponseStatusException.class,()->gateway.generateForModelName("local","different-model",messages,32));
        assertEquals(409,error.getStatusCode().value());
        assertNull(received.get());
        assertEquals("391",gateway.generateForModelName("local","fixture-model",messages,32).content());
    }
    @Test void runtimeLimitsReflectConfiguration(){
        var custom=new ModelGateway("","","","","","",4,12,90);
        assertEquals(new ModelGateway.RuntimeLimits(4,0,12,90),custom.runtimeLimits());
        assertEquals(new ModelGateway.RuntimeLimits(2,0,8,40),gateway.runtimeLimits());
    }
    @Test void rejectsInvalidRuntimeLimits(){
        assertThrows(IllegalArgumentException.class,()->new ModelGateway("","","","","","",0,8,40));
        assertThrows(IllegalArgumentException.class,()->new ModelGateway("","","","","","",33,8,40));
        assertThrows(IllegalArgumentException.class,()->new ModelGateway("","","","","","",2,61,40));
        assertThrows(IllegalArgumentException.class,()->new ModelGateway("","","","","","",2,8,241));
    }
    @Test void localConcurrencyLimitMustFitGlobalLimit(){
        assertThrows(IllegalArgumentException.class,()->new ModelGateway("","","","","","",2,8,40,3));
        assertThrows(IllegalArgumentException.class,()->new ModelGateway("","","","","","",2,8,40,0));
        var custom=new ModelGateway("","","","","","",4,8,40,2);
        assertEquals(new ModelGateway.LocalRuntime(2,0,0,0,false),custom.localRuntime());
    }
    @Test void localSlotsAndCountersRecoverAfterProviderFailure(){
        var messages=List.of(ModelGateway.message("user","test"));
        status=503;
        assertThrows(ResponseStatusException.class,()->gateway.generate("local",messages,32));
        assertEquals(new ModelGateway.LocalRuntime(1,0,0,0,false),gateway.localRuntime());
        assertEquals(new ModelGateway.RuntimeCounters(1,0,0,1),gateway.runtimeCounters());
        status=200;
        assertEquals("391",gateway.generate("local",messages,32).content());
        assertEquals(new ModelGateway.RuntimeCounters(2,0,1,1,1,0,"14"),gateway.runtimeCounters());
        assertEquals(0,gateway.runtimeLimits().activeRequests());
    }
    @Test void concurrentLocalRequestIsRejectedWithoutLeakingGlobalSlot() throws Exception {
        holdResponse=true;
        var messages=List.of(ModelGateway.message("user","test"));
        var executor=java.util.concurrent.Executors.newSingleThreadExecutor();
        try{
            var first=executor.submit(()->gateway.generate("local",messages,32));
            assertTrue(entered.await(5,java.util.concurrent.TimeUnit.SECONDS));
            assertEquals(1,gateway.localRuntime().activeRequests());
            var error=assertThrows(ResponseStatusException.class,()->gateway.generate("local",messages,32));
            assertEquals(429,error.getStatusCode().value());
            assertEquals(1,gateway.runtimeLimits().activeRequests());
            assertEquals(1,gateway.runtimeCounters().rejected());
            release.countDown();
            assertEquals("391",first.get(5,java.util.concurrent.TimeUnit.SECONDS).content());
            assertEquals(0,gateway.localRuntime().activeRequests());
            assertEquals(0,gateway.runtimeLimits().activeRequests());
            assertEquals("391",gateway.generate("local",messages,32).content());
            assertEquals(new ModelGateway.RuntimeCounters(2,1,2,0,2,0,"28"),gateway.runtimeCounters());
        }finally{release.countDown();executor.shutdownNow();}
    }
    @Test void inconsistentProviderTotalsRemainUnknown(){
        response="""
            {"choices":[{"message":{"content":"OK"}}],"usage":{"prompt_tokens":12,"completion_tokens":3,"total_tokens":2}}
            """;
        var answer=gateway.generate("local",List.of(ModelGateway.message("user","test")),32);
        assertNull(answer.tokens());
        assertEquals(12L,answer.promptTokens());
        assertEquals(3L,answer.completionTokens());
        assertEquals("OK",answer.content());
        response="""
            {"choices":[{"message":{"content":"OK"}}],"usage":{"prompt_tokens":9223372036854775807,"completion_tokens":1,"total_tokens":10}}
            """;
        assertNull(gateway.generate("local",List.of(ModelGateway.message("user","test")),32).tokens());
    }
    @Test void runtimeUsageCountsKnownAndUnknownSuccessfulResponses(){
        var messages=List.of(ModelGateway.message("user","test"));
        gateway.generate("local",messages,32);
        response="{\"choices\":[{\"message\":{\"content\":\"OK\"}}]}";
        gateway.generate("local",messages,32);
        assertEquals(new ModelGateway.RuntimeCounters(2,0,2,0,1,1,"14"),gateway.runtimeCounters());
    }
    @Test void directCacheAvoidsRepeatProviderCallAndCanBeCleared(){
        var first=gateway.generateDirectCached("local","test",32);
        assertFalse(first.cacheHit());assertEquals(1,first.calls());
        var next=gateway.generateDirectCached("local","test",32);
        assertTrue(next.cacheHit());assertEquals(0,next.calls());assertEquals(0L,next.answer().tokens());
        assertEquals(1,gateway.runtimeCounters().accepted());
        assertFalse(gateway.generateDirectCached("local","test",64).cacheHit());
        gateway.clearCache();
        assertEquals(0,gateway.cacheStatus().entries());
        assertFalse(gateway.generateDirectCached("local","test",32).cacheHit());
    }
    @Test void incompleteResponsesAreNotCached(){
        response="{\"choices\":[{\"message\":{\"content\":\"partial\"},\"finish_reason\":\"length\"}]}";
        assertFalse(gateway.generateDirectCached("local","test",32).cacheHit());
        assertFalse(gateway.generateDirectCached("local","test",32).cacheHit());
        assertEquals(0,gateway.cacheStatus().entries());
    }
    @Test void concurrentIdenticalAuthorizedRequestsShareOneProviderCall() throws Exception {
        holdResponse=true;
        var executor=java.util.concurrent.Executors.newFixedThreadPool(2);
        try{
            var first=executor.submit(()->gateway.generateDirectCached("local","shared",32));
            assertTrue(entered.await(5,java.util.concurrent.TimeUnit.SECONDS));
            var second=executor.submit(()->gateway.generateDirectCached("local","shared",32));
            long deadline=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(3);
            while(gateway.cacheStatus().waiting()==0&&System.nanoTime()<deadline)Thread.sleep(10);
            assertEquals(1,gateway.cacheStatus().waiting());
            release.countDown();
            assertEquals(1,first.get(5,java.util.concurrent.TimeUnit.SECONDS).calls());
            var follower=second.get(5,java.util.concurrent.TimeUnit.SECONDS);
            assertTrue(follower.coalesced());assertEquals(0,follower.calls());assertEquals(0L,follower.answer().tokens());
            assertEquals(1,gateway.runtimeCounters().accepted());
            assertEquals(1,gateway.cacheStatus().coalesced());
            assertEquals(0,gateway.cacheStatus().inFlight());
        }finally{release.countDown();executor.shutdownNow();}
    }
    @Test void sharedFailureReleasesWaitersAndAllowsRetry() throws Exception {
        holdResponse=true;status=503;
        var executor=java.util.concurrent.Executors.newFixedThreadPool(2);
        try{
            var first=executor.submit(()->gateway.generateDirectCached("local","failure",32));
            assertTrue(entered.await(5,java.util.concurrent.TimeUnit.SECONDS));
            var second=executor.submit(()->gateway.generateDirectCached("local","failure",32));
            long deadline=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(3);
            while(gateway.cacheStatus().waiting()==0&&System.nanoTime()<deadline)Thread.sleep(10);
            assertEquals(1,gateway.cacheStatus().waiting());
            release.countDown();
            assertThrows(java.util.concurrent.ExecutionException.class,()->first.get(5,java.util.concurrent.TimeUnit.SECONDS));
            assertThrows(java.util.concurrent.ExecutionException.class,()->second.get(5,java.util.concurrent.TimeUnit.SECONDS));
            assertEquals(1,gateway.cacheStatus().waitFailed());
            assertEquals(0,gateway.cacheStatus().waiting());
            assertEquals(0,gateway.cacheStatus().inFlight());
            assertEquals(0,gateway.cacheStatus().entries());
            status=200;
            assertFalse(gateway.generateDirectCached("local","failure",32).cacheHit());
        }finally{release.countDown();executor.shutdownNow();}
    }
    @Test void streamsRealHttpDeltasAndReleasesSlots(){
        contentType="text/event-stream";
        response="data: {\"choices\":[{\"delta\":{\"content\":\"你\"}}]}\n\n"
            +"data: {\"choices\":[{\"delta\":{\"content\":\"好\"},\"finish_reason\":\"stop\"}]}\n\n"
            +"data: {\"choices\":[],\"usage\":{\"prompt_tokens\":10,\"completion_tokens\":2}}\n\n"
            +"data: [DONE]\n\n";
        var parts=new java.util.ArrayList<String>();
        var result=gateway.stream("local",List.of(ModelGateway.message("user","test")),32,parts::add);
        assertEquals(List.of("你","好"),parts);
        assertEquals("你好",result.content());
        assertEquals(12L,result.tokens());
        assertNotNull(result.firstTextMs());
        assertEquals(1,gateway.performance().groups().get(1).firstTextSamples());
        assertTrue(received.get().contains("\"stream\":true"));
        assertEquals(new ModelGateway.RuntimeCounters(1,0,1,0,1,0,"12"),gateway.runtimeCounters());
        assertEquals(0,gateway.runtimeLimits().activeRequests());
        assertEquals(0,gateway.localRuntime().activeRequests());
    }
    @Test void truncatedStreamRetainsDeltaButFailsAndReleasesSlots(){
        contentType="text/event-stream";
        response="data: {\"choices\":[{\"delta\":{\"content\":\"partial\"}}]}\n\n";
        var parts=new java.util.ArrayList<String>();
        assertThrows(ResponseStatusException.class,()->gateway.stream("local",List.of(ModelGateway.message("user","test")),32,parts::add));
        assertEquals(List.of("partial"),parts);
        assertEquals(1,gateway.runtimeCounters().failed());
        assertEquals(0,gateway.runtimeLimits().activeRequests());
        assertEquals(0,gateway.localRuntime().activeRequests());
    }
    @Test void realUpstreamFailuresApplyCooldownAndSuccessClearsIt(){
        var messages=List.of(ModelGateway.message("user","test"));
        assertEquals(0,gateway.routingCooldownRemainingMs("local"));
        status=400;
        assertThrows(ResponseStatusException.class,()->gateway.generate("local",messages,32));
        assertEquals(0,gateway.routingCooldownRemainingMs("local"));
        status=402;
        assertThrows(ResponseStatusException.class,()->gateway.generate("local",messages,32));
        assertTrue(gateway.routingCooldownRemainingMs("local")>0);
        assertTrue(gateway.routingCooldownRemainingMs("local")<=300000);
        status=200;
        gateway.generate("local",messages,32);
        assertEquals(0,gateway.routingCooldownRemainingMs("local"));
        status=429;
        assertThrows(ResponseStatusException.class,()->gateway.generate("local",messages,32));
        assertTrue(gateway.routingCooldownRemainingMs("local")>0);
        assertTrue(gateway.routingCooldownRemainingMs("local")<=60000);
    }
    @Test void evaluationFingerprintIsStableAndSeparatesEndpointsWithoutIncludingCredentials(){
        var first=new ModelGateway("https://api.example.com/v1","fixture","key-one","","","");
        var rotated=new ModelGateway("https://api.example.com/v1","fixture","key-two","","","");
        var changed=new ModelGateway("https://other.example.com/v1","fixture","key-one","","","");
        String fingerprint=ModelGateway.evaluationFingerprint(first.configurationIdentity("cloud"));
        assertNotNull(fingerprint);
        assertTrue(fingerprint.matches("[0-9a-f]{64}"));
        assertEquals(fingerprint,ModelGateway.evaluationFingerprint(rotated.configurationIdentity("cloud")));
        assertNotEquals(fingerprint,ModelGateway.evaluationFingerprint(changed.configurationIdentity("cloud")));
        assertNull(ModelGateway.evaluationFingerprint(null));
        assertNull(ModelGateway.evaluationFingerprint(new Object()));
    }

    @Test void streamingUsesSameProviderFailurePolicyAsDirectInference(){
        var messages=List.of(ModelGateway.message("user","test"));
        for(int code:new int[]{400,401,402,403,404,429,503}){
            status=code;response="{\"error\":\"private provider detail\"}";
            var direct=assertThrows(ResponseStatusException.class,()->gateway.generate("local",messages,32));
            var stream=assertThrows(ResponseStatusException.class,()->gateway.stream("local",messages,32,part->{}));
            assertEquals(direct.getReason(),stream.getReason());
            assertFalse(stream.getReason().contains("private provider detail"));
            assertEquals(0,gateway.localRuntime().activeRequests());
            if(code!=400)assertTrue(gateway.routingCooldownRemainingMs("local")>0);
        }
        status=200;contentType="text/event-stream";
        response="data: {\"choices\":[{\"delta\":{\"content\":\"ok\"},\"finish_reason\":\"stop\"}]}\n\n"
            +"data: [DONE]\n\n";
        assertEquals("ok",gateway.stream("local",messages,32,part->{}).content());
        assertEquals(0,gateway.routingCooldownRemainingMs("local"));
        assertEquals(0,gateway.runtimeLimits().activeRequests());
    }
    @Test void directCacheRejectsInvisibleAndInvalidEncodedOutput(){
        for(String jsonContent:List.of("\\u200b","bad\\u0000")){
            response="{\"choices\":[{\"message\":{\"content\":\""+jsonContent+"\"},\"finish_reason\":\"stop\"}]}";
            assertFalse(gateway.generateDirectCached("local","same",32).cacheHit());
            assertFalse(gateway.generateDirectCached("local","same",32).cacheHit());
            assertEquals(0,gateway.cacheStatus().entries());
        }
        assertEquals(4,gateway.runtimeCounters().accepted());
    }

}
