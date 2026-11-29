package cn.acx.model;

import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;

class OllamaServiceTest {
    private final tools.jackson.databind.json.JsonMapper json=tools.jackson.databind.json.JsonMapper.builder().build();
    @Test void residencyPreservesReportedZeroAndUnknownMetrics(){
        var result=OllamaService.parseResidency(json.readTree("""
            {"models":[{"name":"qwen3:4b","size":4294967296,"size_vram":0,"context_length":4096,"expires_at":"2026-01-01T00:00:00Z"},{"name":"deepseek-r1:8b","size":5000000000}]}
            """));
        assertEquals(2,result.size());assertEquals("deepseek-r1:8b",result.getFirst().name());
        assertNull(result.getFirst().vramBytes());assertNull(result.getFirst().contextLength());
        assertEquals(0L,result.getLast().vramBytes());assertEquals(4294967296L,result.getLast().bytes());
        assertEquals(4096L,result.getLast().contextLength());
        assertTrue(OllamaService.parseResidency(json.readTree("{\"models\":[]}")).isEmpty());
    }
    @Test void malformedResidencyFailsInsteadOfReportingEmpty(){
        for(String raw:java.util.List.of("{}","{\"models\":[{\"name\":\"m\",\"size\":-1}]}","{\"models\":[{\"name\":\"m\",\"size\":\"3\"}]}","{\"models\":[{\"name\":\"m\",\"size\":3,\"size_vram\":-1}]}"))
            assertThrows(IllegalArgumentException.class,()->OllamaService.parseResidency(json.readTree(raw)));
    }
    @Test void idleRuntimeHasNoRecoverableJob(){
        var service=new OllamaService("http://127.0.0.1:11434");
        try{assertNull(service.activeDownload().job());}
        finally{service.close();}
    }
    @Test void acceptsNormalOllamaTags() {
        assertEquals("qwen3:4b",OllamaService.validateModelName(" qwen3:4b "));
        assertEquals("deepseek-r1:8b",OllamaService.validateModelName("deepseek-r1:8b"));
        assertEquals("namespace/model:latest",OllamaService.validateModelName("namespace/model:latest"));
    }
    @Test void rejectsUnsafeOrMalformedModelTags() {
        for(String name:new String[]{"","../secret","/etc/passwd","model//tag","model:","http://127.0.0.1","model?x=1","model name"})
            assertThrows(ResponseStatusException.class,()->OllamaService.validateModelName(name));
        assertThrows(ResponseStatusException.class,()->OllamaService.validateModelName(null));
    }
}
