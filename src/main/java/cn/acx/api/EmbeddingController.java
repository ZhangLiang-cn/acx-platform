package cn.acx.api;

import cn.acx.context.EmbeddingGateway;
import cn.acx.context.VectorIndexService;
import java.util.UUID;
import java.util.Map;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/embedding")
public class EmbeddingController {
    private final EmbeddingGateway gateway;
    private final VectorIndexService index;
    public EmbeddingController(EmbeddingGateway gateway,VectorIndexService index){this.gateway=gateway;this.index=index;}
    public record Build(UUID id,boolean consent){}
    @GetMapping("/index/document/{id}") public Object documentStatus(@PathVariable UUID id){return index.documentStatus(id);}
    @GetMapping("/index") public Object indexStatus(){return index.status();}
    @PostMapping("/index/build-next") public Object buildNext(@RequestBody Build input){return index.buildNext(input.id(),input.consent());}
    @GetMapping("/status") public Object status(){return gateway.status();}
    @PostMapping("/probe") public Object probe(){
        long started=System.nanoTime();
        double[] vector=gateway.embed("ACX embedding connection test");
        return Map.of("dimensions",vector.length,"elapsedMs",(System.nanoTime()-started)/1_000_000,"model",gateway.status().model(),"testedAt",java.time.Instant.now().toString());
    }
}
