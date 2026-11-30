package cn.acx.task;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TaskOutputTest {
    @Test void preservesShortOutput(){
        assertEquals("",TaskService.bounded(null,16));
        assertEquals("完整😀",TaskService.bounded("完整😀",16));
        assertEquals("1234567890123456",TaskService.bounded("1234567890123456",16));
    }
    @Test void includesMarkerWithinLimit(){
        String result=TaskService.bounded("a".repeat(100),16);
        assertTrue(result.endsWith("\n[已截断]"));
        assertEquals(16,result.length());
    }
    @Test void neverSplitsSurrogatePair(){
        String result=TaskService.bounded("a".repeat(9)+"😀"+"b".repeat(20),16);
        assertTrue(result.endsWith("\n[已截断]"));
        assertTrue(result.length()<=16);
        assertFalse(result.codePoints().anyMatch(cp->cp>=0xD800&&cp<=0xDFFF));
    }
}
