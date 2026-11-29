package cn.acx.api;
import cn.acx.cognitive.BudgetPolicyService;
import org.springframework.web.bind.annotation.*;
@RestController
@RequestMapping("/api/v1/budget-policies")
public class BudgetPolicyController {
    private final BudgetPolicyService service;
    public BudgetPolicyController(BudgetPolicyService service){this.service=service;}
    @GetMapping public Object list(){return service.list();}
    @PostMapping public Object create(@RequestBody BudgetPolicyService.Create request){return service.create(request);}
    @GetMapping("/current") public Object current(){return service.current();}
    @PostMapping("/activate") public Object activate(@RequestBody BudgetPolicyService.Switch request){return service.activate(request);}
    @GetMapping("/history") public Object history(){return service.history();}
}
