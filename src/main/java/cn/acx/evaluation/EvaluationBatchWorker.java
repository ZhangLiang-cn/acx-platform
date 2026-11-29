package cn.acx.evaluation;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import cn.acx.model.ModelGateway;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Component
public class EvaluationBatchWorker {
    private static final Logger log=LoggerFactory.getLogger(EvaluationBatchWorker.class);
    private final EvaluationBatchService batches;
    private final EvaluationService evaluations;
    private final ModelGateway gateway;
    public EvaluationBatchWorker(EvaluationBatchService batches,EvaluationService evaluations,ModelGateway gateway){
        this.batches=batches;this.evaluations=evaluations;this.gateway=gateway;
    }
    @Scheduled(fixedDelay=1500)
    public void tick(){
        var claim=batches.claim();
        if(claim==null)return;
        EvaluationService.Run run;
        try{
            if(!claim.modelName().equals(gateway.modelName(claim.modelId()))) {
                batches.finish(claim,null,"模型名称已变更，请创建新批次");
                return;
            }
            if(claim.budgetPolicyId()!=null){
                var trial=evaluations.runBudgetTrialForFingerprint(new BudgetPolicyExperiment.Request(claim.budgetPolicyId(),claim.modelId(),claim.question(),claim.expected(),true),claim.configFingerprint());
                String error="OBSERVED_PAIR".equals(trial.report().status())?null:"专项实验结果不可比较，已停止后续题目";
                batches.finishBudgetTrial(claim,trial.id(),error);
                return;
            }
            run=evaluations.runForFingerprint(new EvaluationService.Request(claim.modelId(),claim.question(),claim.expected(),claim.budget()),claim.configFingerprint());
        }catch(Exception e){
            log.warn("Batch item execution failed: batch={}, item={}, type={}",claim.batchId(),claim.itemNo(),e.getClass().getSimpleName());
            batches.finish(claim,null,"评测执行异常，可能已产生费用，请检查实验历史");
            return;
        }
        String error=run.results().stream().anyMatch(r->r.errorCode()!=null)?"存在模型调用异常，已停止后续题目":null;
        batches.finish(claim,run.id(),error);
    }
}
