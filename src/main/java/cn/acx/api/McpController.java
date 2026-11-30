package cn.acx.api;

import cn.acx.mcp.McpHttpClient;
import cn.acx.mcp.McpProtocol;
import cn.acx.mcp.McpExecutionPolicy;
import java.util.Map;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/mcp")
public class McpController {
    private final McpHttpClient client;
    private final McpExecutionPolicy policy;
    private final cn.acx.tool.ToolAuditService audit;
    private final cn.acx.mcp.McpRuntimeGate gate;
    public McpController(McpHttpClient client,McpExecutionPolicy policy,cn.acx.tool.ToolAuditService audit,cn.acx.mcp.McpRuntimeGate gate){this.client=client;this.policy=policy;this.audit=audit;this.gate=gate;}
    @GetMapping("/status") public Object status(){
        var state=gate.state();
        return Map.of("runtimePaused",state.paused(),"runtimeRevision",state.revision(),"configured",client.configured(),"protocolVersion",McpProtocol.VERSION,
            "transport","HTTPS_JSON","executionEnabled",client.configured()&&policy.enabled()&&!state.paused(),"allowedTools",policy.allowedTools(),"authorizationConfigured",policy.enabled());
    }
    @GetMapping("/runtime-policy") public Object runtimePolicy(){return gate.state();}
    @GetMapping("/runtime-policy/history") public Object runtimeHistory(){return gate.history();}
    @PostMapping("/runtime-policy") public Object runtimePolicy(@RequestBody cn.acx.mcp.McpRuntimeGate.Change change){return gate.change(change);}
    public record ExecutionRequest(String name,Map<String,Object> arguments,boolean confirmed){}
    @PostMapping("/execute") public Object execute(@RequestBody ExecutionRequest request){
        if(!request.confirmed())throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST,"请确认本次远程工具执行");
        gate.requireOpen();
        policy.requireAllowed(request.name());
        return audit.executeRemote(request.name(),()->client.execute(request.name(),request.arguments(),policy,gate::requireOpen));
    }
    @PostMapping("/discover") public Object discover(){return client.discover();}
}
