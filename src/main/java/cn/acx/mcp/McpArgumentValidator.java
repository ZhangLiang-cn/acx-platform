package cn.acx.mcp;

import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Conservative subset of JSON Schema; not a complete JSON Schema implementation. */
public final class McpArgumentValidator {
    private McpArgumentValidator(){}
    public static void validate(Map<?,?> schema,Map<String,Object> arguments){
        if(schema==null||arguments==null||!"object".equals(schema.get("type")))reject();
        check(schema,arguments,0);
    }
    private static void check(Map<?,?> schema,Object value,int depth){
        if(depth>16)reject();
        Object type=schema.get("type");
        if(type instanceof String t){
            boolean valid=switch(t){
                case "object" -> value instanceof Map<?,?>;
                case "array" -> value instanceof List<?>;
                case "string" -> value instanceof String;
                case "boolean" -> value instanceof Boolean;
                case "number" -> value instanceof Number;
                case "integer" -> value instanceof Number n && integral(n);
                case "null" -> value==null;
                default -> false;
            };
            if(!valid)reject();
        }else if(type!=null)reject();
        if(schema.get("enum") instanceof List<?> choices&&!choices.contains(value))reject();
        if(value instanceof Map<?,?> map){
            if(schema.get("required") instanceof List<?> required)
                for(Object key:required)if(!(key instanceof String)||!map.containsKey(key))reject();
            Map<?,?> props=schema.get("properties") instanceof Map<?,?> p?p:Map.of();
            for(var entry:map.entrySet()){
                if(!(entry.getKey() instanceof String))reject();
                if(props.get(entry.getKey()) instanceof Map<?,?> child)check(child,entry.getValue(),depth+1);
                else if(Boolean.FALSE.equals(schema.get("additionalProperties")))reject();
                else if(schema.get("additionalProperties") instanceof Map<?,?> additional)check(additional,entry.getValue(),depth+1);
            }
        }
        if(value instanceof List<?> list&&schema.get("items") instanceof Map<?,?> item)
            for(Object element:list)check(item,element,depth+1);
    }
    private static boolean integral(Number n){
        try{return new java.math.BigDecimal(n.toString()).stripTrailingZeros().scale()<=0;}
        catch(NumberFormatException e){return false;}
    }
    private static void reject(){throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"工具参数不符合基础 Schema 约束");}
}
