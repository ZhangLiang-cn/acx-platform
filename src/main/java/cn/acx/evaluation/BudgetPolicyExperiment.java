package cn.acx.evaluation;

import cn.acx.cognitive.BudgetPolicyService;
import cn.acx.cognitive.TaskComplexity;
import cn.acx.model.ModelGateway;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Isolated single-question experiment; only the requested output cap differs. */
public final class BudgetPolicyExperiment {
    public static final String PROTOCOL="budget-cap-pair-v1";
    private BudgetPolicyExperiment(){}
    public record Request(UUID policyId,String modelId,String question,String expected,boolean consent){}
    public record Report(String protocol,String modelId,String configurationFingerprint,BudgetPolicyService.Policy policy,
        TaskComplexity.Assessment complexity,int baselineCap,int candidateCap,String order,int attemptedCalls,
        EqualBudgetExperiment.Stage baseline,EqualBudgetExperiment.Stage candidate,Long totalTokens,Long tokenDelta,
        String status){}
    static void validate(Request r){
        if(r==null||r.policyId()==null||!r.consent())throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"须选择候选版本并授权两次模型调用");
        EvaluationService.validateExactText(r.modelId(),200,"模型 ID");
        EvaluationService.validateExactText(r.question(),8000,"题目");
        EvaluationService.validateExactText(r.expected(),2000,"标准答案");
    }
    static Report run(ModelGateway gateway,BudgetPolicyService.Policy policy,Request r){
        return run(gateway,policy,r,java.util.concurrent.ThreadLocalRandom.current().nextBoolean());
    }
    static Report run(ModelGateway gateway,BudgetPolicyService.Policy policy,Request r,boolean candidateFirst){
        return runPinned(gateway,policy,r,candidateFirst,null);
    }
    static Report runPinned(ModelGateway gateway,BudgetPolicyService.Policy policy,Request r,boolean candidateFirst,String expectedFingerprint){
        var identity=gateway.configurationIdentity(r.modelId());
        String fp=ModelGateway.evaluationFingerprint(identity);
        if(expectedFingerprint!=null&&!expectedFingerprint.equals(fp))throw new ResponseStatusException(HttpStatus.CONFLICT,"专项评测模型配置已变化，请创建新批次");
        if(fp==null)throw new ResponseStatusException(HttpStatus.CONFLICT,"模型配置不可用");
        var complexity=TaskComplexity.assess(r.question(),0,0,false);
        int baselineCap=BudgetPolicyService.baseline(complexity.level()).tokens();
        int candidateCap=BudgetPolicyService.allocation(policy,complexity.level()).tokens();
        var messages=List.of(ModelGateway.message("system","仔细检查题目约束，只输出最终答案。"),ModelGateway.message("user",r.question()));
        EqualBudgetExperiment.Stage a,b;
        if(candidateFirst){
            b=EqualBudgetExperiment.attempt(gateway,r.modelId(),r.expected(),identity,messages,candidateCap);
            a=EqualBudgetExperiment.attempt(gateway,r.modelId(),r.expected(),identity,messages,baselineCap);
        }else{
            a=EqualBudgetExperiment.attempt(gateway,r.modelId(),r.expected(),identity,messages,baselineCap);
            b=EqualBudgetExperiment.attempt(gateway,r.modelId(),r.expected(),identity,messages,candidateCap);
        }
        // Incomplete generation is an observed failure, not a pass or silently discarded sample.
        // Dispatch/encoding/cap violations require separate investigation, not a quality claim.
        boolean comparable=observed(a)&&observed(b);
        Long delta=a.tokens()==null||b.tokens()==null?null:b.tokens()-a.tokens();
        return new Report(PROTOCOL,r.modelId(),fp,policy,complexity,baselineCap,candidateCap,candidateFirst?"CANDIDATE_FIRST":"BASELINE_FIRST",
            2,a,b,EvaluationService.add(a.tokens(),b.tokens()),delta,comparable?"OBSERVED_PAIR":"INCONCLUSIVE");
    }
    private static boolean observed(EqualBudgetExperiment.Stage s){
        return Set.of("PASSED","ANSWER_MISMATCH","INCOMPLETE_OUTPUT","EMPTY_OUTPUT").contains(s.outcome());
    }
}
