package cn.acx.evaluation;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class PairedEvaluationEvidenceTest {
    private ModelEvaluationEvidence.Sample s(boolean passed,int calls,Long tokens){return new ModelEvaluationEvidence.Sample(passed?"PASSED":"ANSWER_MISMATCH",passed,calls,null,tokens,1);}
    @Test void pairsOnlySameRunAndSeparatesEqualDispatchAndKnownUsage(){
        var r=PairedEvaluationEvidence.summarize(List.of(
            Map.of("ACX",s(true,1,10L),"RETRY_CONTROL",s(false,2,30L)),
            Map.of("ACX",s(false,2,20L),"RETRY_CONTROL",s(true,2,40L)),
            Map.of("ACX",s(true,2,null),"RETRY_CONTROL",s(true,2,20L)),
            Map.of("ACX",s(false,2,10L)),
            Map.of("RETRY_CONTROL",s(true,2,20L)),
            Map.of("ACX",s(true,1,10L),"RETRY_CONTROL",s(false,1,20L))));
        assertEquals(6,r.runs());assertEquals(3,r.validPairs());assertEquals(3,r.excluded());
        assertEquals(1,r.bothPassed());assertEquals(1,r.enhancedOnly());assertEquals(1,r.controlOnly());
        assertEquals(0.0,r.accuracyDelta());assertEquals(2,r.equalCallPairs());assertEquals(-0.5,r.equalCallAccuracyDelta());
        assertEquals(2,r.knownTokenPairs());assertEquals(15.0,r.enhancedMeanTokens());assertEquals(35.0,r.controlMeanTokens());
        assertEquals(30.0,r.enhancedTokensPerSuccess());assertEquals(70.0,r.controlTokensPerSuccess());
        assertEquals(-1.0/3,r.meanCallDelta(),1e-10);
    }
    @Test void noEvidenceAndZeroSuccessAreNotZeroCost(){
        var empty=PairedEvaluationEvidence.summarize(List.of(Map.of()));
        assertNull(empty.accuracyDelta());assertNull(empty.enhancedMeanTokens());assertNull(empty.equalCallAccuracyDelta());
        var failed=PairedEvaluationEvidence.summarize(List.of(Map.of("ACX",s(false,2,10L),"RETRY_CONTROL",s(false,2,20L))));
        assertEquals(1,failed.neither());assertNull(failed.enhancedTokensPerSuccess());assertNull(failed.controlTokensPerSuccess());
    }
}
