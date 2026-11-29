package cn.acx.evaluation;

import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class ModelEvaluationEvidenceTest {
    private ModelEvaluationEvidence.Sample sample(String outcome,boolean passed,int calls,String error,Long tokens){
        return new ModelEvaluationEvidence.Sample(outcome,passed,calls,error,tokens,10);
    }
    @Test void excludesUnknownInvalidAndInconsistentResults(){
        var s=ModelEvaluationEvidence.summarize(List.of(
            sample("PASSED",true,1,null,10L),sample("ANSWER_MISMATCH",false,1,null,null),
            sample("PASSED",false,1,null,20L),sample("PROVIDER_ERROR",false,1,"failure",null),
            sample(null,true,1,null,100L),sample("PASSED",true,0,null,5L)));
        assertEquals(6,s.total());assertEquals(2,s.valid());assertEquals(1,s.passed());
        assertEquals(4,s.excluded());assertEquals(1,s.knownTokens());assertEquals(0.5,s.passRate());
        assertEquals(10.0,s.meanTokens());assertEquals("LIMITED",s.evidenceLevel());
    }
    @Test void modeSpecificCallCountsCannotPolluteEvidence(){
        var rows=List.of(sample("PASSED",true,1,null,10L),sample("PASSED",true,2,null,20L));
        assertEquals(1,ModelEvaluationEvidence.summarize(rows,"DIRECT").valid());
        assertEquals(10.0,ModelEvaluationEvidence.summarize(rows,"DIRECT").meanTokens());
        assertEquals(1,ModelEvaluationEvidence.summarize(rows,"RETRY_CONTROL").valid());
        assertEquals(20.0,ModelEvaluationEvidence.summarize(rows,"RETRY_CONTROL").meanTokens());
    }
    @Test void absentEvidenceIsNotZeroAccuracy(){
        var s=ModelEvaluationEvidence.summarize(List.of());
        assertNull(s.passRate());assertNull(s.wilsonLower95());assertNull(s.meanTokens());
        assertEquals("NONE",s.evidenceLevel());
    }
    @Test void wilsonLowerPenalizesSmallSamples(){
        assertEquals(0,ModelEvaluationEvidence.wilsonLower(0,20));
        assertTrue(ModelEvaluationEvidence.wilsonLower(20,20)>ModelEvaluationEvidence.wilsonLower(1,1));
        assertEquals(0.3126737697,ModelEvaluationEvidence.wilsonLower(6,10),1e-9);
        assertThrows(IllegalArgumentException.class,()->ModelEvaluationEvidence.wilsonLower(2,1));
    }
}
