package cn.acx.evaluation;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class BudgetBatchEvidenceTest {
    private BudgetBatchEvidence.Report sample(String split,int n,boolean regress,boolean missing,long candidate){
        var id=UUID.randomUUID();var policy=UUID.randomUUID();
        var rows=new ArrayList<BudgetBatchEvidence.Row>();
        for(int i=0;i<n;i++)rows.add(new BudgetBatchEvidence.Row(id,policy,"m","fp",split,0,"COMPLETED",true,true,!regress||i!=0,100L,missing&&i==0?null:candidate,20L,10L));
        return BudgetBatchEvidence.aggregate(rows);
    }
    @Test void holdoutRequiresFullCoverageNoRegressionAndMeasuredSavings(){
        assertTrue(sample("HOLDOUT",10,false,false,90).holdoutReady());
        assertFalse(sample("DEV",10,false,false,90).holdoutReady());
        assertFalse(sample("HOLDOUT",9,false,false,90).holdoutReady());
        assertFalse(sample("HOLDOUT",10,true,false,90).holdoutReady());
        assertFalse(sample("HOLDOUT",10,false,true,90).holdoutReady());
        assertFalse(sample("HOLDOUT",10,false,false,99).holdoutReady());
    }
    @Test void paretoDropsStrictlyDominatedCandidate(){
        var a=sample("DEV",10,false,false,80);
        var b=sample("DEV",10,false,false,90);
        assertEquals(List.of(a),BudgetBatchEvidence.front(List.of(a,b)));
    }
}
