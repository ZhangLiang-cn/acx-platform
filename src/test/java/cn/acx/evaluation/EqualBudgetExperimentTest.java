package cn.acx.evaluation;
import cn.acx.model.ModelGateway;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;
class EqualBudgetExperimentTest {
    private ModelGateway.Answer answer(String value,long completion){return new ModelGateway.Answer(value,10L,8L,completion,"stop",2);}
    @Test void sharedInitialAndEqualCapsDoNotSendExpectedAnswer(){
        var gateway=mock(ModelGateway.class);
        var real=new ModelGateway("","","","http://127.0.0.1:11434/v1","fixture","");
        var identity=real.configurationIdentity("local");
        when(gateway.configurationIdentity("local")).thenReturn(identity);
        var prompts=new ArrayList<List<Map<String,String>>>();
        var limits=new ArrayList<Integer>();
        when(gateway.generateForConfiguration(eq("local"),same(identity),anyList(),anyInt())).thenAnswer(call->{
            prompts.add(List.copyOf(call.getArgument(2)));limits.add(call.getArgument(3));
            return answer(prompts.size()==2?"SECRET_EXPECTED":"wrong",2);
        });
        var req=new EqualBudgetExperiment.Request("local","Question","SECRET_EXPECTED",129,true);
        EqualBudgetExperiment.validate(req);
        var report=EqualBudgetExperiment.run(gateway,req);
        assertEquals(List.of(64,65,65),limits);assertEquals(129,report.perPathOutputCap());assertEquals(194,report.experimentOutputCap());
        assertEquals(3,report.attemptedCalls());assertEquals("COMPARABLE",report.status());
        assertTrue(report.feedback().passed());assertFalse(report.blind().passed());
        assertEquals(30L,report.experimentTokens());assertEquals(20L,report.feedbackPathTokens());
        assertEquals(prompts.get(1).subList(0,3),prompts.get(2).subList(0,3));
        assertTrue(prompts.stream().flatMap(List::stream).noneMatch(m->m.get("content").contains("SECRET_EXPECTED")));
        verify(gateway,times(3)).generateForConfiguration(eq("local"),same(identity),anyList(),anyInt());
    }
    @Test void invalidInitialStopsBranchesAndUnreportedUsageStaysUnknown(){
        var gateway=mock(ModelGateway.class);
        var real=new ModelGateway("","","","http://127.0.0.1:11434/v1","fixture","");
        var identity=real.configurationIdentity("local");
        when(gateway.configurationIdentity("local")).thenReturn(identity);
        when(gateway.generateForConfiguration(eq("local"),same(identity),anyList(),eq(32))).thenReturn(new ModelGateway.Answer("wrong",null,null,33L,"stop",2));
        var report=EqualBudgetExperiment.run(gateway,new EqualBudgetExperiment.Request("local","Question","answer",64,true));
        assertEquals("INCONCLUSIVE",report.status());assertEquals("OUTPUT_CAP_EXCEEDED",report.initial().outcome());assertNotNull(report.initial().error());
        assertEquals(1,report.attemptedCalls());assertNull(report.feedback());assertNull(report.experimentTokens());
        verify(gateway,times(1)).generateForConfiguration(eq("local"),same(identity),anyList(),anyInt());
    }
    @Test void invalidBudgetAndConsentAreRejected(){
        assertThrows(ResponseStatusException.class,()->EqualBudgetExperiment.validate(new EqualBudgetExperiment.Request("local","q","a",63,true)));
        assertThrows(ResponseStatusException.class,()->EqualBudgetExperiment.validate(new EqualBudgetExperiment.Request("local","q","a",128,false)));
    }
}
