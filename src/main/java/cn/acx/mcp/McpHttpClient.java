package cn.acx.mcp;

import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.Semaphore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

@Service
public class McpHttpClient {
    private final URI endpoint;
    private final RestClient client;
    private final Semaphore slot=new Semaphore(1);
    public McpHttpClient(@Value("${ACX_MCP_URL:}") String url){
        endpoint=url.isBlank()?null:validateEndpoint(url);
        var factory=new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).followRedirects(HttpClient.Redirect.NEVER).build());
        factory.setReadTimeout(Duration.ofSeconds(15));
        client=RestClient.builder().requestFactory(factory).build();
    }
    static URI validateEndpoint(String url){
        URI uri=URI.create(url);
        if(!"https".equals(uri.getScheme())||uri.getHost()==null||uri.getUserInfo()!=null||uri.getFragment()!=null||uri.getQuery()!=null)
            throw new IllegalArgumentException("ACX_MCP_URL must be a fixed HTTPS endpoint");
        return uri;
    }
    public boolean configured(){return endpoint!=null;}
    public record Discovery(String protocolVersion,List<McpProtocol.Tool> tools,boolean more){}
    public Discovery discover(){
        if(endpoint==null)throw new ResponseStatusException(HttpStatus.CONFLICT,"MCP 服务尚未配置");
        if(!slot.tryAcquire())throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,"MCP 正在连接，请稍后重试");
        String session=null;
        try{
            String id=UUID.randomUUID().toString();
            var init=exchange(McpProtocol.initialize(id),null,false);
            session=init.session();
            McpProtocol.validateInitialization(McpProtocol.requireResult(id,init.body()));
            exchange(McpProtocol.initialized(),session,true);
            String listId=UUID.randomUUID().toString();
            var tools=new ArrayList<McpProtocol.Tool>();
            var names=new HashSet<String>();
            var cursors=new HashSet<String>();
            String cursor=null;
            for(int pageIndex=0;pageIndex<4;pageIndex++){
                if(pageIndex>0)listId=UUID.randomUUID().toString();
                var page=McpProtocol.parseTools(McpProtocol.requireResult(listId,exchange(McpProtocol.listTools(listId,cursor),session,false).body()));
                for(var tool:page.tools()){
                    if(!names.add(tool.name()))throw new IllegalArgumentException("Duplicate MCP tool across pages");
                    tools.add(tool);
                }
                cursor=page.nextCursor();
                if(cursor==null)break;
                if(!cursors.add(cursor))throw new IllegalArgumentException("Repeated MCP pagination cursor");
            }
            return new Discovery(McpProtocol.VERSION,List.copyOf(tools),cursor!=null);
        }catch(RuntimeException e){
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,"MCP 连接或协议校验失败");
        }finally{try{if(session!=null)closeSession(session);}finally{slot.release();}}
    }
    public McpProtocol.ToolResult execute(String name,Map<String,Object> args,McpExecutionPolicy policy,Runnable requireOpen){
        requireOpen.run();
        policy.requireAllowed(name);
        if(endpoint==null)throw new ResponseStatusException(HttpStatus.CONFLICT,"MCP 服务尚未配置");
        if(args==null)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"缺少工具参数");
        try{
            if(new tools.jackson.databind.ObjectMapper().writeValueAsBytes(args).length>32768)
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"工具参数超过 32 KiB");
        }catch(tools.jackson.core.JacksonException e){throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"工具参数格式无效");}
        String id=UUID.randomUUID().toString();
        Map<String,Object> call=McpProtocol.callTool(id,name,args);
        if(!slot.tryAcquire())throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,"MCP 正在处理请求");
        String session=null;
        try{
            String initId=UUID.randomUUID().toString();
            var init=exchange(McpProtocol.initialize(initId),null,false);
            session=init.session();
            McpProtocol.validateInitialization(McpProtocol.requireResult(initId,init.body()));
            exchange(McpProtocol.initialized(),session,true);
            McpArgumentValidator.validate(findToolSchema(name,session),args);
            requireOpen.run();
            return McpProtocol.parseToolResult(McpProtocol.requireResult(id,exchange(call,session,false).body()));
        }catch(ResponseStatusException e){throw e;}
        catch(RuntimeException e){
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,"远程工具执行结果未确认，请勿自动重试");
        }finally{try{if(session!=null)closeSession(session);}finally{slot.release();}}
    }
    private Map<?,?> findToolSchema(String name,String session){
        String cursor=null;
        var seen=new HashSet<String>();
        for(int i=0;i<4;i++){
            String id=UUID.randomUUID().toString();
            var page=McpProtocol.parseTools(McpProtocol.requireResult(id,exchange(McpProtocol.listTools(id,cursor),session,false).body()));
            for(var tool:page.tools())if(tool.name().equals(name))return tool.inputSchema();
            cursor=page.nextCursor();
            if(cursor==null)break;
            if(!seen.add(cursor))throw new IllegalArgumentException("Repeated MCP cursor");
        }
        throw new ResponseStatusException(HttpStatus.CONFLICT,"当前工具目录中未找到已授权工具，未执行调用");
    }
    private void closeSession(String session){
        try{
            client.delete().uri(endpoint).header("Mcp-Session-Id",session)
                .header("MCP-Protocol-Version",McpProtocol.VERSION)
                .exchange((request,response)->Boolean.TRUE);
        }catch(RuntimeException e){
            org.slf4j.LoggerFactory.getLogger(McpHttpClient.class).warn("MCP session termination failed: {}",e.getClass().getSimpleName());
        }
    }
    private record Reply(Map<?,?> body,String session){}
    private Reply exchange(Map<String,Object> message,String session,boolean notification){
        var req=client.post().uri(endpoint).contentType(MediaType.APPLICATION_JSON)
            .accept(MediaType.APPLICATION_JSON,MediaType.TEXT_EVENT_STREAM);
        if(session!=null)req.header("Mcp-Session-Id",session);
        if(!"initialize".equals(message.get("method")))req.header("MCP-Protocol-Version",McpProtocol.VERSION);
        return req.body(message).exchange((request,response)->{
            int status=response.getStatusCode().value();
            if(notification&&status==202)return new Reply(Map.of(),session);
            if(status!=200||response.getHeaders().getContentType()==null||!MediaType.APPLICATION_JSON.isCompatibleWith(response.getHeaders().getContentType()))
                throw new IllegalArgumentException("Unsupported MCP response");
            byte[] data=response.getBody().readNBytes(262145);
            if(data.length>262144)throw new IllegalArgumentException("MCP response too large");
            var mapper=new tools.jackson.databind.ObjectMapper();
            Map<?,?> body=mapper.readValue(data,Map.class);
            String returned=response.getHeaders().getFirst("Mcp-Session-Id");
            if(returned!=null&&(returned.length()>512||!returned.matches("[!-~]+")))throw new IllegalArgumentException("Invalid session");
            return new Reply(body,returned==null?session:returned);
        });
    }
}
