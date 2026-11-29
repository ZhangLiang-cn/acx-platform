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
}
