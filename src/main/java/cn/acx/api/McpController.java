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
            "transport","HTTPS_JSON","executionEnabled",false,"allowedTools",policy.allowedTools(),"authorizationConfigured",policy.enabled());
    }
    @PostMapping("/discover") public Object discover(){return client.discover();}
}
