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
    public McpController(McpHttpClient client,McpExecutionPolicy policy){this.client=client;this.policy=policy;}
    @GetMapping("/status") public Object status(){
        return Map.of("configured",client.configured(),"protocolVersion",McpProtocol.VERSION,
            "transport","HTTPS_JSON","executionEnabled",client.configured()&&policy.enabled(),"allowedTools",policy.allowedTools(),"authorizationConfigured",policy.enabled());
    }
    public record ExecutionRequest(String name,Map<String,Object> arguments,boolean confirmed){}
    @PostMapping("/execute") public Object execute(@RequestBody ExecutionRequest request){
        if(!request.confirmed())throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST,"请确认本次远程工具执行");
        policy.requireAllowed(request.name());
        return client.execute(request.name(),request.arguments(),policy);
    }
    @PostMapping("/discover") public Object discover(){return client.discover();}
}
