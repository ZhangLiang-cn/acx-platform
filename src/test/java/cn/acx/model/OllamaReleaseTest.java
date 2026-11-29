package cn.acx.model;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;

class OllamaReleaseTest {
    @Test void confirmedReleaseRequiresObservedResidencyAndNeverDeletesFiles() throws Exception {
        var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        var resident=new AtomicBoolean(true);
        var keepResident=new AtomicBoolean(true);
        var calls=new AtomicInteger();
        var sent=new AtomicReference<String>();
        server.createContext("/api/ps",exchange->{
            byte[] body=(resident.get()?"{\"models\":[{\"name\":\"test:latest\",\"size\":100}]}":"{\"models\":[]}").getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200,body.length);
            try(var out=exchange.getResponseBody()){out.write(body);}
        });
        server.createContext("/api/generate",exchange->{
            calls.incrementAndGet();
            sent.set(new String(exchange.getRequestBody().readAllBytes(),StandardCharsets.UTF_8));
            if(!keepResident.get())resident.set(false);
            exchange.sendResponseHeaders(200,-1);
            exchange.close();
        });
        server.start();
        var service=new OllamaService("http://127.0.0.1:"+server.getAddress().getPort());
        try{
            assertThrows(ResponseStatusException.class,()->service.release("test:latest",false));
            assertEquals(0,calls.get());
            assertEquals("NOT_RESIDENT",service.release("absent:latest",true).outcome());
            assertEquals(0,calls.get());
            assertEquals("STILL_RESIDENT",service.release("test:latest",true).outcome());
            keepResident.set(false);
            var result=service.release("test:latest",true);
            assertEquals("RELEASED",result.outcome());
            assertTrue(result.snapshot().models().isEmpty());
            assertEquals(2,calls.get());
            var json=tools.jackson.databind.json.JsonMapper.builder().build().readTree(sent.get());
            assertEquals("test:latest",json.path("model").asText());
            assertEquals(0,json.path("keep_alive").asInt(-1));
            assertFalse(json.path("stream").asBoolean(true));
            assertTrue(json.path("prompt").isMissingNode());
            assertEquals("NOT_RESIDENT",service.release("test:latest",true).outcome());
            assertEquals(2,calls.get());
        }finally{service.close();server.stop(0);}
    }
}
