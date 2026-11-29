package cn.acx.evaluation;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class DatasetRepeatEvidenceTest {
    private DatasetRepeatEvidence.Row row(UUID batch,int repeat,int item,String mode,boolean passed){
        return new DatasetRepeatEvidence.Row(batch,repeat,"COMPLETED","fixture",item,true,mode,new ModelEvaluationEvidence.Sample(passed?"PASSED":"ANSWER_MISMATCH",passed,2,null,10L,1));
    }
    @Test void repeatedQuestionsAreCountedSeparatelyFromTrials(){
        var a=UUID.randomUUID();var b=UUID.randomUUID();
        var report=DatasetRepeatEvidence.aggregate(UUID.randomUUID(),List.of(
            row(a,1,1,"ACX",true),row(a,1,1,"RETRY_CONTROL",false),
            row(a,1,2,"ACX",true),row(a,1,2,"RETRY_CONTROL",true),
            row(b,2,1,"ACX",false),row(b,2,1,"RETRY_CONTROL",true),
            row(b,2,2,"ACX",true),row(b,2,2,"RETRY_CONTROL",false)));
        assertEquals(4,report.pooled().validPairs());assertEquals(2,report.distinctPlannedQuestions());
        assertEquals(2,report.fullyObservedQuestions());assertEquals(0.25,report.questionMeanDelta());assertEquals("COMPLETE",report.status());
    }
}
