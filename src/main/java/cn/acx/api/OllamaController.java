package cn.acx.api;

import cn.acx.model.OllamaService;
import java.util.Map;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/ollama")
public class OllamaController {
    public record PullRequest(String model) {}
    public record DeleteRequest(String model) {}
    public record ReleaseRequest(String model,boolean confirmed) {}
    private final OllamaService ollama;
    public OllamaController(OllamaService ollama){this.ollama=ollama;}
    @GetMapping public Object status(){return ollama.status();}
    @GetMapping("/residency") public Object residency(){return ollama.residency();}
    @PostMapping("/pulls") public Object pull(@RequestBody PullRequest request){return ollama.startPull(request==null?null:request.model());}
    @GetMapping("/pulls/active") public Object activeDownload(){return ollama.activeDownload();}
    @GetMapping("/pulls/{id}") public Object pullStatus(@PathVariable String id){return ollama.pullStatus(id);}
    @PostMapping("/residency/release") public Object release(@RequestBody ReleaseRequest request){return ollama.release(request==null?null:request.model(),request!=null&&request.confirmed());}
    @PostMapping("/models/delete") public Object deleteModel(@RequestBody DeleteRequest request){ollama.deleteModel(request==null?null:request.model());return Map.of("deleted",true);}
}
