package cn.acx.api;

import cn.acx.evaluation.ModelEvaluationEvidence;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/model-evaluation-evidence")
public class ModelEvaluationEvidenceController {
    private final ModelEvaluationEvidence evidence;
    public ModelEvaluationEvidenceController(ModelEvaluationEvidence evidence){this.evidence=evidence;}
    @GetMapping public Object profiles(){return evidence.profiles();}
}
