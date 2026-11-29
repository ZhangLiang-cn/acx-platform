package cn.acx.evaluation;

import cn.acx.model.ModelGateway;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class EvaluationBatchWorkerTest {
    private final EvaluationBatchService batches = mock(EvaluationBatchService.class);
    private final EvaluationService evaluations = mock(EvaluationService.class);
    private final ModelGateway gateway = mock(ModelGateway.class);
    private final EvaluationBatchWorker worker = new EvaluationBatchWorker(batches, evaluations, gateway);
    private final EvaluationBatchService.Claim claim = new EvaluationBatchService.Claim(
        UUID.randomUUID(), 1, "model-id", "model-name", 128, "question", "answer", "pinned-fingerprint");

    @Test void passesPinnedFingerprintToEvaluation() {
        UUID runId = UUID.randomUUID();
        var request = new EvaluationService.Request("model-id", "question", "answer", 128);
        when(batches.claim()).thenReturn(claim);
        when(gateway.modelName("model-id")).thenReturn("model-name");
        when(evaluations.runForFingerprint(request, "pinned-fingerprint")).thenReturn(
            new EvaluationService.Run(runId, "model-id", "model-name",
                List.of(new EvaluationService.Result("DIRECT", "answer", true, 1, 10L, 5, null)), 128));
        worker.tick();
        verify(evaluations).runForFingerprint(request, "pinned-fingerprint");
        verify(batches).finish(claim, runId, null);
    }

    @Test void changedModelNameNeverDispatchesEvaluation() {
        when(batches.claim()).thenReturn(claim);
        when(gateway.modelName("model-id")).thenReturn("changed");
        worker.tick();
        verifyNoInteractions(evaluations);
        verify(batches).finish(eq(claim), isNull(), contains("模型名称已变更"));
    }

    @Test void failedEvaluationStopsBatchAndPreservesUncertainBilling() {
        when(batches.claim()).thenReturn(claim);
        when(gateway.modelName("model-id")).thenReturn("model-name");
        when(evaluations.runForFingerprint(any(), eq("pinned-fingerprint"))).thenThrow(new IllegalStateException("failure"));
        worker.tick();
        verify(batches).finish(eq(claim), isNull(), contains("可能已产生费用"));
    }

    @Test void budgetClaimDispatchesOnlySpecializedProtocol(){
        UUID policy=UUID.randomUUID(),trialId=UUID.randomUUID();
        var c=new EvaluationBatchService.Claim(claim.batchId(),1,"model-id","model-name",512,"question","answer","pinned-fingerprint",policy);
        var request=new BudgetPolicyExperiment.Request(policy,"model-id","question","answer",true);
        var report=mock(BudgetPolicyExperiment.Report.class);
        when(report.status()).thenReturn("OBSERVED_PAIR");
        when(batches.claim()).thenReturn(c);when(gateway.modelName("model-id")).thenReturn("model-name");
        when(evaluations.runBudgetTrialForFingerprint(request,"pinned-fingerprint")).thenReturn(new BudgetTrialArchive.Stored(trialId,"now","question","answer",report));
        worker.tick();
        verify(evaluations).runBudgetTrialForFingerprint(request,"pinned-fingerprint");
        verifyNoMoreInteractions(evaluations);
        verify(batches).finishBudgetTrial(c,trialId,null);
    }
}
