package cn.acx.api;

import cn.acx.model.OllamaService;
import cn.acx.model.ModelGateway;
import cn.acx.model.ModelConfigurationService;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import java.util.Map;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/ollama")
public class OllamaController {
    public record PullRequest(String model) {}
    public record DeleteRequest(String model) {}
    public record ReleaseRequest(String model,boolean confirmed) {}
    private final OllamaService ollama;
    private final ModelGateway gateway;
    private final ModelConfigurationService config;
    public OllamaController(OllamaService ollama,ModelGateway gateway,ModelConfigurationService config){this.ollama=ollama;this.gateway=gateway;this.config=config;}
    @GetMapping public Object status(){return ollama.status();}
    @GetMapping("/models/details") public Object details(@RequestParam String model){return ollama.inspect(model);}
    @GetMapping("/residency") public Object residency(){return ollama.residency();}
    @GetMapping("/pulls") public Object history(){return ollama.downloadHistory();}
    @PostMapping("/pulls") public Object pull(@RequestBody PullRequest request){return ollama.startPull(request==null?null:request.model());}
    @GetMapping("/pulls/active") public Object activeDownload(){return ollama.activeDownload();}
    @GetMapping("/pulls/{id}") public Object pullStatus(@PathVariable String id){return ollama.pullStatus(id);}
    @PostMapping("/residency/release") public Object release(@RequestBody ReleaseRequest request){
        if(request==null||!request.confirmed())throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"请确认释放模型驻留资源");
        return gateway.withLocalMaintenance(()->ollama.release(request.model(),true));
    }
    @PostMapping("/models/register") public Object register(@RequestBody PullRequest request){
        return config.registerBundled(ollama,request==null?null:request.model());
    }
    @PostMapping("/models/delete") public Object deleteModel(@RequestBody DeleteRequest request){
        config.deleteBundledFile(ollama,request==null?null:request.model());
        return Map.of("deleted",true);
    }
}
