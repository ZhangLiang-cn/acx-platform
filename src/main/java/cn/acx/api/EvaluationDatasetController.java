package cn.acx.api;
import cn.acx.evaluation.EvaluationDatasetService;
import java.util.Map;
import java.util.UUID;
import org.springframework.web.bind.annotation.*;
@RestController
@RequestMapping("/api/v1/evaluation-datasets")
public class EvaluationDatasetController {
    private final EvaluationDatasetService service;
    public EvaluationDatasetController(EvaluationDatasetService service){this.service=service;}
    @GetMapping public Object list(){return service.list();}
    @PostMapping public Object create(@RequestBody EvaluationDatasetService.Create request){return service.create(request);}
    @PostMapping("/{id}/batches") public Object batches(@PathVariable UUID id,@RequestBody EvaluationDatasetService.BatchRequest request){return service.createBatches(id,request);}
    @PostMapping("/{id}/delete") public Object delete(@PathVariable UUID id){service.delete(id);return Map.of("deleted",true);}
}
