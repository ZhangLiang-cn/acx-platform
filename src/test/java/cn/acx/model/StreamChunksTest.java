package cn.acx.model;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;
class StreamChunksTest {
    @Test void combinesIncrementalTextAndUsage(){
        var parts=new ArrayList<String>();
        var decoder=new StreamChunks(parts::add,System.nanoTime());
        decoder.accept("{\"choices\":[{\"index\":0,\"delta\":{\"role\":\"assistant\"}}]}");
        decoder.accept("{\"choices\":[{\"index\":0,\"delta\":{\"content\":\"你\"}}]}");
        decoder.accept("{\"choices\":[{\"index\":0,\"delta\":{\"content\":\"好\"},\"finish_reason\":\"stop\"}]}");
        decoder.accept("{\"choices\":[],\"usage\":{\"prompt_tokens\":10,\"completion_tokens\":2}}");
        var result=decoder.finish();
        assertEquals(List.of("你","好"),parts);
        assertEquals("你好",result.content());
        assertEquals(12L,result.tokens());
        assertNotNull(result.firstTextMs());
    }
    @Test void rejectsProviderErrorsAndMissingFinish(){
        var decoder=new StreamChunks(v->{},System.nanoTime());
        assertThrows(ResponseStatusException.class,()->decoder.accept("{\"error\":{\"message\":\"secret\"}}"));
        decoder.accept("{\"choices\":[{\"delta\":{\"content\":\"partial\"}}]}");
        assertThrows(ResponseStatusException.class,decoder::finish);
    }
    @Test void rejectsChoiceAfterFinishAndBlankFinishReason(){
        var decoder=new StreamChunks(v->{},System.nanoTime());
        decoder.accept("{\"choices\":[{\"delta\":{\"content\":\"ok\"},\"finish_reason\":\"stop\"}]}");
        assertThrows(ResponseStatusException.class,()->decoder.accept("{\"choices\":[{\"delta\":{\"content\":\"extra\"}}]}"));
        var fresh=new StreamChunks(v->{},System.nanoTime());
        assertThrows(ResponseStatusException.class,()->fresh.accept("{\"choices\":[{\"delta\":{\"content\":\"ok\"},\"finish_reason\":\"\"}]}"));
    }
}
