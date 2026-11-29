package cn.acx.api;

import cn.acx.mcp.McpHttpClient;
import cn.acx.mcp.McpProtocol;
import java.util.Map;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/mcp")
public class McpController {
    private final McpHttpClient client;
    public McpController(McpHttpClient client){this.client=client;}
    @GetMapping("/status") public Object status(){
        return Map.of("configured",client.configured(),"protocolVersion",McpProtocol.VERSION,
            "transport","HTTPS_JSON","executionEnabled",false);
    }
    @PostMapping("/discover") public Object discover(){return client.discover();}
}
