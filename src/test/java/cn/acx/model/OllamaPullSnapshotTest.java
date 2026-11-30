package cn.acx.model;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import static org.junit.jupiter.api.Assertions.*;
class OllamaPullSnapshotTest {
    private final JsonMapper json=JsonMapper.builder().build();
    @Test void publishesLayerSnapshotAndIndependentTerminalState(){
        var job=new OllamaService.PullJob("id","m:latest");
        assertEquals("QUEUED",job.view().state());
        assertFalse(job.accept(json.readTree("{\"status\":\"pulling layer\",\"completed\":9,\"total\":10}")));
        var prior=job.view();
        assertEquals(9L,prior.completed());
        assertFalse(job.accept(json.readTree("{\"status\":\"verifying digest\"}")));
        assertEquals(0L,job.view().total());
        assertEquals(10L,prior.total());
        assertTrue(job.accept(json.readTree("{\"status\":\"success\"}")));
        assertEquals("SUCCEEDED",job.view().state());
        assertEquals(0L,job.view().total());
    }
    @Test void rejectsMalformedProgressWithoutMutatingSnapshot(){
        var job=new OllamaService.PullJob("id","m:latest");
        var before=job.view();
        for(String raw:java.util.List.of("{}","{\"status\":\"pull\",\"completed\":11,\"total\":10}","{\"status\":\"pull\",\"completed\":-1}","{\"status\":\"pull\",\"total\":\"10\"}","{\"error\":\"private details\"}"))
            assertThrows(IllegalArgumentException.class,()->job.accept(json.readTree(raw)));
        assertSame(before,job.view());
    }
}
