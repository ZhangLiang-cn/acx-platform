package cn.acx.api;

import cn.acx.evaluation.EvaluationBatchService;
import java.util.Map;
import java.util.UUID;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/evaluation-batches")
public class EvaluationBatchController {
    private final EvaluationBatchService service;
    public EvaluationBatchController(EvaluationBatchService service){this.service=service;}
    @PostMapping public Object create(@RequestBody EvaluationBatchService.Create input){return Map.of("id",service.create(input));}
    @GetMapping public Object list(){return service.list();}
    @GetMapping("/{id}") public Object detail(@PathVariable UUID id){return service.detail(id);}
    @PostMapping("/{id}/start") public Object start(@PathVariable UUID id){service.start(id);return Map.of("accepted",true);}
    @PostMapping("/{id}/resume-remaining") public Object resumeRemaining(@PathVariable UUID id){service.resumeRemaining(id);return Map.of("accepted",true);}
    @PostMapping("/{id}/pause") public Object pause(@PathVariable UUID id){service.pause(id);return Map.of("accepted",true);}
    @PostMapping("/{id}/cancel") public Object cancel(@PathVariable UUID id){service.cancel(id);return Map.of("accepted",true);}
}
