package cn.acx.api;

import cn.acx.context.EmbeddingGateway;
import java.util.Map;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/embedding")
public class EmbeddingController {
    private final EmbeddingGateway gateway;
    public EmbeddingController(EmbeddingGateway gateway){this.gateway=gateway;}
    @GetMapping("/status") public Object status(){return gateway.status();}
    @PostMapping("/probe") public Object probe(){
        long started=System.nanoTime();
        double[] vector=gateway.embed("ACX embedding connection test");
        return Map.of("dimensions",vector.length,"elapsedMs",(System.nanoTime()-started)/1_000_000,"model",gateway.status().model(),"testedAt",java.time.Instant.now().toString());
    }
}
