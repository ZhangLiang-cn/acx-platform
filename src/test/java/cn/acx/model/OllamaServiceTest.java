package cn.acx.model;

import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;

class OllamaServiceTest {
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
