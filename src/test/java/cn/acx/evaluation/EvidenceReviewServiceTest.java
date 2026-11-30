package cn.acx.evaluation;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class EvidenceReviewServiceTest {
    private DatasetRepeatEvidence.Report report(int questions,int repeats,boolean gain,boolean known){
        var rows=new ArrayList<DatasetRepeatEvidence.Row>();
        for(int repeat=1;repeat<=repeats;repeat++){
            UUID batch=UUID.randomUUID();
            for(int item=1;item<=questions;item++){
                var a=new ModelEvaluationEvidence.Sample("PASSED",true,1,null,known?10L:null,1);
                boolean pass=!gain||item!=1;
                var b=new ModelEvaluationEvidence.Sample(pass?"PASSED":"ANSWER_MISMATCH",pass,2,null,20L,1);
                rows.add(new DatasetRepeatEvidence.Row(batch,repeat,"COMPLETED","fp",item,true,"ACX",a));
                rows.add(new DatasetRepeatEvidence.Row(batch,repeat,"COMPLETED","fp",item,true,"RETRY_CONTROL",b));
            }
        }
        return DatasetRepeatEvidence.aggregate(UUID.randomUUID(),rows);
    }
    @Test void gateRequiresCoverageGainAndMeasuredCost(){
        assertTrue(EvidenceReviewService.assess(true,report(10,2,true,true)).eligible());
        assertFalse(EvidenceReviewService.assess(false,report(10,2,true,true)).eligible());
        assertFalse(EvidenceReviewService.assess(true,report(9,2,true,true)).eligible());
        assertFalse(EvidenceReviewService.assess(true,report(10,1,true,true)).eligible());
        assertFalse(EvidenceReviewService.assess(true,report(10,2,false,true)).eligible());
        assertFalse(EvidenceReviewService.assess(true,report(10,2,true,false)).eligible());
    }
}
