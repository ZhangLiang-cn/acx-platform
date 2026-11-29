package cn.acx.mcp;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;
class McpArgumentValidatorTest {
    private final Map<String,Object> schema=Map.of("type","object","required",List.of("query"),"additionalProperties",false,"properties",Map.of("query",Map.of("type","string"),"limit",Map.of("type","integer"),"tags",Map.of("type","array","items",Map.of("type","string"))));
    @Test void acceptsValidArguments(){
        assertDoesNotThrow(()->McpArgumentValidator.validate(schema,Map.of("query","测试","limit",10,"tags",List.of("a"))));
    }
    @Test void rejectsMissingOrUnexpectedArguments(){
        reject(Map.of());
        reject(Map.of("query","test","unknown",true));
    }
    @Test void rejectsWrongTypes(){
        reject(Map.of("query",false));
        reject(Map.of("query","test","limit",1.5));
        reject(Map.of("query","test","tags",List.of(1)));
    }
    private void reject(Map<String,Object> args){
        assertEquals(400,assertThrows(ResponseStatusException.class,()->McpArgumentValidator.validate(schema,args)).getStatusCode().value());
    }
}
