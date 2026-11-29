package cn.acx.mcp;

import java.util.*;

/** Transport-independent MCP messages. No network or process execution. */
public final class McpProtocol {
    private McpProtocol(){}
    public static final String VERSION="2025-03-26";
    public static Map<String,Object> initialize(String id){
        return request(id,"initialize",Map.of("protocolVersion",VERSION,"capabilities",Map.of(),"clientInfo",Map.of("name","ACX","version","0.1.0")));
    }
    public static Map<String,Object> initialized(){
        return Map.of("jsonrpc","2.0","method","notifications/initialized");
    }
    public static Map<String,Object> listTools(String id,String cursor){
        if(cursor!=null&&(cursor.isBlank()||cursor.length()>4096))throw new IllegalArgumentException("无效分页游标");
        return request(id,"tools/list",cursor==null?Map.of():Map.of("cursor",cursor));
    }
    public static Map<String,Object> callTool(String id,String name,Map<String,Object> arguments){
        if(name==null||name.isBlank()||name.length()>256||arguments==null||arguments.size()>128)
            throw new IllegalArgumentException("MCP 工具名称或参数无效");
        return request(id,"tools/call",Map.of("name",name,"arguments",new LinkedHashMap<>(arguments)));
    }
    public record ToolResult(List<?> content,boolean error){}
    public static ToolResult parseToolResult(Map<?,?> result){
        if(result==null||!(result.get("content") instanceof List<?> content)||content.size()>256)
            throw new IllegalArgumentException("MCP 工具结果结构无效");
        Object error=result.get("isError");
        if(error!=null&&!(error instanceof Boolean))throw new IllegalArgumentException("MCP 工具状态无效");
        for(Object part:content){
            if(!(part instanceof Map<?,?> item)||!(item.get("type") instanceof String type)||type.isBlank())
                throw new IllegalArgumentException("MCP 工具内容结构无效");
        }
        return new ToolResult(Collections.unmodifiableList(new ArrayList<>(content)),Boolean.TRUE.equals(error));
    }
    private static Map<String,Object> request(String id,String method,Map<String,Object> params){
        if(id==null||id.isBlank()||id.length()>128)throw new IllegalArgumentException("无效请求编号");
        return Map.of("jsonrpc","2.0","id",id,"method",method,"params",params);
    }
    public static Map<?,?> requireResult(String id,Map<?,?> response){
        if(id==null||response==null||!"2.0".equals(response.get("jsonrpc"))||!id.equals(response.get("id")))
            throw new IllegalArgumentException("MCP 响应协议或请求编号不匹配");
        if(response.containsKey("error"))throw new IllegalArgumentException("MCP 服务返回错误");
        if(!(response.get("result") instanceof Map<?,?> result))throw new IllegalArgumentException("MCP 响应缺少对象结果");
        return result;
    }
    public static void validateInitialization(Map<?,?> result){
        if(result==null||!VERSION.equals(result.get("protocolVersion"))||!(result.get("capabilities") instanceof Map<?,?>)||!(result.get("serverInfo") instanceof Map<?,?>))
            throw new IllegalArgumentException("MCP 初始化响应或协议版本不兼容");
    }

    public record Tool(String name,String description,Map<?,?> inputSchema){}
    public record ToolPage(List<Tool> tools,String nextCursor){}
    public static ToolPage parseTools(Map<?,?> result){
        if(result==null||!(result.get("tools") instanceof List<?> rows)||rows.size()>256)
            throw new IllegalArgumentException("MCP 工具目录无效或超过单页限制");
        var names=new HashSet<String>();
        var tools=new ArrayList<Tool>();
        for(Object row:rows){
            if(!(row instanceof Map<?,?> item)||!(item.get("name") instanceof String name)||name.isBlank()||name.length()>256||!names.add(name)
                ||!(item.get("inputSchema") instanceof Map<?,?> schema)||!"object".equals(schema.get("type")))
                throw new IllegalArgumentException("MCP 工具名称或参数定义无效");
            Object raw=item.get("description");
            if(raw!=null&&(!(raw instanceof String description)||description.length()>16000))
                throw new IllegalArgumentException("MCP 工具描述无效");
            tools.add(new Tool(name,raw==null?"":(String)raw,Collections.unmodifiableMap(new LinkedHashMap<>(schema))));
        }
        Object cursor=result.get("nextCursor");
        if(cursor!=null&&(!(cursor instanceof String value)||value.isBlank()||value.length()>4096))
            throw new IllegalArgumentException("MCP 分页游标无效");
        return new ToolPage(List.copyOf(tools),(String)cursor);
    }
}
