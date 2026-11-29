package cn.acx.api;
import cn.acx.evaluation.EvaluationDatasetService;
import java.util.Map;
import java.util.UUID;
import org.springframework.web.bind.annotation.*;
@RestController
@RequestMapping("/api/v1/evaluation-datasets")
public class EvaluationDatasetController {
    private final EvaluationDatasetService service;
    private final cn.acx.evaluation.DatasetRepeatEvidence evidence;
    private final cn.acx.evaluation.EvidenceReviewService reviews;
    public EvaluationDatasetController(EvaluationDatasetService service,cn.acx.evaluation.DatasetRepeatEvidence evidence,cn.acx.evaluation.EvidenceReviewService reviews){this.service=service;this.evidence=evidence;this.reviews=reviews;}
    @GetMapping public Object list(){return service.list();}
    @PostMapping public Object create(@RequestBody EvaluationDatasetService.Create request){return service.create(request);}
    @PostMapping("/{id}/batches") public Object batches(@PathVariable UUID id,@RequestBody EvaluationDatasetService.BatchRequest request){return service.createBatches(id,request);}
    @GetMapping("/{id}/groups") public Object groups(@PathVariable UUID id){return evidence.groups(id);}
    @GetMapping("/{id}/groups/{groupId}") public Object report(@PathVariable UUID id,@PathVariable UUID groupId){return evidence.report(id,groupId);}
    @GetMapping("/{id}/groups/{groupId}/gate") public Object gate(@PathVariable UUID id,@PathVariable UUID groupId){return reviews.gate(id,groupId);}
    @GetMapping("/{id}/groups/{groupId}/reviews") public Object reviews(@PathVariable UUID id,@PathVariable UUID groupId){return reviews.history(id,groupId);}
    @PostMapping("/{id}/groups/{groupId}/reviews") public Object review(@PathVariable UUID id,@PathVariable UUID groupId,@RequestBody cn.acx.evaluation.EvidenceReviewService.Request request){return reviews.review(id,groupId,request);}
    @PostMapping("/{id}/budget-batch") public Object budgetBatch(@PathVariable UUID id,@RequestBody EvaluationDatasetService.BudgetBatchRequest request){return service.createBudgetBatch(id,request);}
    @PostMapping("/{id}/delete") public Object delete(@PathVariable UUID id){service.delete(id);return Map.of("deleted",true);}
}
