package cn.acx.api;

import cn.acx.context.RetrievalEvaluationService;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/retrieval-evaluations")
public class RetrievalEvaluationController {
    private final RetrievalEvaluationService evaluations;
    public RetrievalEvaluationController(RetrievalEvaluationService evaluations){this.evaluations=evaluations;}
    @PostMapping("/run")
    public RetrievalEvaluationService.Result run(@RequestBody RetrievalEvaluationService.Request input){
        return evaluations.evaluate(input);
    }
}
