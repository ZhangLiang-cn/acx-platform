package cn.acx.tool;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;

class LocalToolRegistryTest {
    private final LocalToolRegistry registry=new LocalToolRegistry();
    @Test void inventoryContainsBothTools(){
        assertEquals(java.util.List.of("decimal-calculator","text-statistics"),registry.list().stream().map(LocalToolRegistry.Descriptor::id).toList());
    }
    @Test void dispatchesCalculator(){
        var execution=registry.execute("decimal-calculator",Map.of("operation","ADD","left","0.1","right","0.2"));
        assertEquals("COMPLETED",execution.status());
        assertEquals(0,execution.modelCalls());
        assertEquals("0.3",((DecimalCalculator.Result)execution.result()).value());
    }
    @Test void handlesUnicodeAndLineEndings(){
        var execution=registry.execute("text-statistics",Map.of("text","中😀\r\nA "));
        var result=(LocalToolRegistry.TextStatistics)execution.result();
        assertEquals(6,result.codePoints());
        assertEquals(3,result.nonWhitespaceCodePoints());
        assertEquals(2,result.lines());
        assertEquals(11,result.utf8Bytes());
        assertEquals(0,execution.modelCalls());
    }
    @Test void rejectsInvalidRequests(){
        assertEquals(404,assertThrows(ResponseStatusException.class,()->registry.execute("missing",Map.of())).getStatusCode().value());
        assertEquals(400,assertThrows(ResponseStatusException.class,()->registry.execute("text-statistics",Map.of())).getStatusCode().value());
        assertEquals(400,assertThrows(ResponseStatusException.class,()->registry.execute("text-statistics",Map.of("text","a","extra","b"))).getStatusCode().value());
        assertEquals(400,assertThrows(ResponseStatusException.class,()->registry.execute("text-statistics",Map.of("text","a".repeat(64001)))).getStatusCode().value());
    }
    @Test void malformedUnicodeCannotProduceMisleadingUtf8ByteCount(){
        assertThrows(ResponseStatusException.class,()->registry.execute("text-statistics",Map.of("text","a"+(char)0xD800)));
        assertThrows(ResponseStatusException.class,()->registry.execute("text-statistics",Map.of("text","a"+(char)0)));
    }
    @Test void emptyTextHasZeroStatistics(){
        assertEquals(new LocalToolRegistry.TextStatistics(0,0,0,0),registry.execute("text-statistics",Map.of("text","")).result());
    }
}
