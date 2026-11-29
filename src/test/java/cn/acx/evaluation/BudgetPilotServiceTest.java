package cn.acx.evaluation;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import cn.acx.cognitive.BudgetPolicyService;
class BudgetPilotServiceTest {
    private BudgetBatchEvidence.Report report(UUID batch,UUID policy,String model,String fp,boolean ready){
        return new BudgetBatchEvidence.Report(batch,policy,model,fp,"HOLDOUT",0,"COMPLETED",10,10,10,10,10,0,100.0,80.0,-1.0,true,ready,null);
    }
    @Test void requiresTwoDifferentPassingBatchesWithSameScope(){
        UUID p=UUID.randomUUID(),a=UUID.randomUUID(),b=UUID.randomUUID();
        var first=report(a,p,"m","fp",true);
        assertTrue(BudgetPilotService.compatible(first,report(b,p,"m","fp",true)));
        assertFalse(BudgetPilotService.compatible(first,first));
        assertFalse(BudgetPilotService.compatible(first,report(b,p,"m","fp",false)));
        assertFalse(BudgetPilotService.compatible(first,report(b,p,"other","fp",true)));
        assertFalse(BudgetPilotService.compatible(first,report(b,p,"m","other",true)));
    }
    @Test void driftRevertsToBaselineWithoutReadingCandidate(){
        var policies=mock(BudgetPolicyService.class);
        var pilot=new BudgetPilotService(null,null,policies,null);
        UUID p=UUID.randomUUID();
        var state=new BudgetPilotService.State("m",p,"fp",2);
        var fallback=pilot.allocation(state,"changed","LOW");
        assertEquals(512,fallback.tokens());assertEquals("PILOT_CONFIG_CHANGED_BASELINE",fallback.strategy());
        verifyNoInteractions(policies);
        when(policies.get(p)).thenReturn(new BudgetPolicyService.Policy(p,"fixture",64,128,256,"now"));
        assertEquals(64,pilot.allocation(state,"fp","LOW").tokens());
    }
}
