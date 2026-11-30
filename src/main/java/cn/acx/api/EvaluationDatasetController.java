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
    private final cn.acx.evaluation.BudgetBatchEvidence budgetEvidence;
    public EvaluationDatasetController(EvaluationDatasetService service,cn.acx.evaluation.DatasetRepeatEvidence evidence,cn.acx.evaluation.EvidenceReviewService reviews,cn.acx.evaluation.BudgetBatchEvidence budgetEvidence){this.service=service;this.evidence=evidence;this.reviews=reviews;this.budgetEvidence=budgetEvidence;}
    @GetMapping public Object list(){return service.list();}
    @PostMapping public Object create(@RequestBody EvaluationDatasetService.Create request){return service.create(request);}
    @PostMapping("/{id}/batches") public Object batches(@PathVariable UUID id,@RequestBody EvaluationDatasetService.BatchRequest request){return service.createBatches(id,request);}
    @GetMapping("/{id}/groups") public Object groups(@PathVariable UUID id){return evidence.groups(id);}
    @GetMapping("/{id}/groups/{groupId}") public Object report(@PathVariable UUID id,@PathVariable UUID groupId){return evidence.report(id,groupId);}
    @GetMapping("/{id}/groups/{groupId}/gate") public Object gate(@PathVariable UUID id,@PathVariable UUID groupId){return reviews.gate(id,groupId);}
    @GetMapping("/{id}/groups/{groupId}/reviews") public Object reviews(@PathVariable UUID id,@PathVariable UUID groupId){return reviews.history(id,groupId);}
    @PostMapping("/{id}/groups/{groupId}/reviews") public Object review(@PathVariable UUID id,@PathVariable UUID groupId,@RequestBody cn.acx.evaluation.EvidenceReviewService.Request request){return reviews.review(id,groupId,request);}
    @PostMapping("/{id}/budget-batch") public Object budgetBatch(@PathVariable UUID id,@RequestBody EvaluationDatasetService.BudgetBatchRequest request){return service.createBudgetBatch(id,request);}
    @GetMapping("/{id}/budget-sweeps") public Object sweepGroups(@PathVariable UUID id){return service.sweepGroups(id);}
    @PostMapping("/{id}/budget-sweep/start") public Object startSweep(@PathVariable UUID id,@RequestBody EvaluationDatasetService.SweepStart request){return service.startBudgetSweep(id,request);}
    @PostMapping("/{id}/budget-sweep/preview") public Object budgetSweepPreview(@PathVariable UUID id,@RequestBody EvaluationDatasetService.BudgetSweepRequest request){return service.previewBudgetSweep(id,request);}
    @PostMapping("/{id}/budget-sweep") public Object budgetSweep(@PathVariable UUID id,@RequestBody EvaluationDatasetService.BudgetSweepRequest request){return service.createBudgetSweep(id,request);}
    @GetMapping("/{id}/budget-batches") public Object budgetBatches(@PathVariable UUID id){return budgetEvidence.reports(id);}
    @GetMapping("/{id}/budget-batches/{batchId}") public Object budgetReport(@PathVariable UUID id,@PathVariable UUID batchId){return budgetEvidence.report(id,batchId);}
    @GetMapping("/{id}/budget-recommendations") public Object recommendations(@PathVariable UUID id,@RequestParam String modelId,@RequestParam String fingerprint,@RequestParam int offset,@RequestParam int count){return budgetEvidence.recommend(id,modelId,fingerprint,offset,count);}
    @PostMapping("/{id}/delete") public Object delete(@PathVariable UUID id){service.delete(id);return Map.of("deleted",true);}
}
