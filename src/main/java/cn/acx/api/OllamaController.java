package cn.acx.api;

import cn.acx.model.OllamaService;
import cn.acx.model.ModelGateway;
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
    public OllamaController(OllamaService ollama,ModelGateway gateway){this.ollama=ollama;this.gateway=gateway;}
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
    @PostMapping("/models/delete") public Object deleteModel(@RequestBody DeleteRequest request){
        String name=request==null||request.model()==null?"":request.model().strip();
        return gateway.withLocalMaintenance(()->{
            if(gateway.list().stream().anyMatch(m->"LOCAL".equals(m.type())&&OllamaService.sameTag(m.name(),name)))
                throw new ResponseStatusException(HttpStatus.CONFLICT,"请先从 ACX 移除该模型注册，再删除文件");
            ollama.deleteModel(name);
            return Map.of("deleted",true);
        });
    }
}
