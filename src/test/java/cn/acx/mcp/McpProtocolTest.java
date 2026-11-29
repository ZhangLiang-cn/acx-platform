package cn.acx.mcp;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class McpProtocolTest {
    @Test void initialization(){
        var request=McpProtocol.initialize("a");
        assertEquals("initialize",request.get("method"));
        var result=Map.of("protocolVersion",McpProtocol.VERSION,"capabilities",Map.of(),"serverInfo",Map.of("name","test","version","1"));
        McpProtocol.validateInitialization(McpProtocol.requireResult("a",Map.of("jsonrpc","2.0","id","a","result",result)));
        assertFalse(McpProtocol.initialized().containsKey("id"));
    }
    @Test void rejectsMismatchedResponse(){
        assertThrows(IllegalArgumentException.class,()->McpProtocol.requireResult("a",Map.of("jsonrpc","2.0","id","b","result",Map.of())));
        assertThrows(IllegalArgumentException.class,()->McpProtocol.requireResult("a",Map.of("jsonrpc","2.0","id","a","error",Map.of("code",-32603))));
    }
    @Test void validatesToolPages(){
        var item=Map.of("name","lookup","inputSchema",Map.of("type","object"));
        var page=McpProtocol.parseTools(Map.of("tools",List.of(item),"nextCursor","next"));
        assertEquals("lookup",page.tools().getFirst().name());
        assertEquals("next",page.nextCursor());
        assertThrows(IllegalArgumentException.class,()->McpProtocol.parseTools(Map.of("tools",List.of(item,item))));
        assertThrows(IllegalArgumentException.class,()->McpProtocol.parseTools(Map.of("tools",List.of(Map.of("name","x","inputSchema",Map.of("type","string"))))));
        assertThrows(IllegalArgumentException.class,()->McpProtocol.parseTools(Map.of("tools",List.of(),"nextCursor"," ")));
    }
}
