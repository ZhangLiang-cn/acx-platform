package cn.acx.api;
import cn.acx.cognitive.BudgetPolicyService;
import org.springframework.web.bind.annotation.*;
@RestController
@RequestMapping("/api/v1/budget-policies")
public class BudgetPolicyController {
    private final BudgetPolicyService service;
    private final cn.acx.evaluation.EvaluationService evaluations;
    public BudgetPolicyController(BudgetPolicyService service,cn.acx.evaluation.EvaluationService evaluations){this.service=service;this.evaluations=evaluations;}
    @GetMapping public Object list(){return service.list();}
    @PostMapping public Object create(@RequestBody BudgetPolicyService.Create request){return service.create(request);}
    @GetMapping("/current") public Object current(){return service.current();}
    @PostMapping("/activate") public Object activate(@RequestBody BudgetPolicyService.Switch request){return service.activate(request);}
    @PostMapping("/trial") public Object trial(@RequestBody cn.acx.evaluation.BudgetPolicyExperiment.Request request){return evaluations.runBudgetTrial(request,service);}
    @GetMapping("/trials") public Object trials(@RequestParam java.util.UUID policyId,@RequestParam(defaultValue="0") int page){return evaluations.budgetTrialHistory(policyId,page);}
    @GetMapping("/trials/{id}") public Object trialDetail(@PathVariable java.util.UUID id){return evaluations.budgetTrialDetail(id);}
    @PostMapping("/trials/{id}/delete") public Object deleteTrial(@PathVariable java.util.UUID id){evaluations.deleteBudgetTrial(id);return java.util.Map.of("deleted",true);}
    @GetMapping("/trial-evidence") public Object evidence(@RequestParam java.util.UUID policyId,@RequestParam String modelId,@RequestParam String fingerprint){return evaluations.budgetTrialEvidence(policyId,modelId,fingerprint);}
    @GetMapping("/history") public Object history(){return service.history();}
}
