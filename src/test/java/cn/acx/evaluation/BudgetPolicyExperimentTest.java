package cn.acx.evaluation;
import cn.acx.cognitive.BudgetPolicyService;
import cn.acx.model.ModelGateway;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;
class BudgetPolicyExperimentTest {
    private final UUID id=UUID.randomUUID();
    private final BudgetPolicyService.Policy policy=new BudgetPolicyService.Policy(id,"candidate",64,128,256,"fixture");
    @Test void pairedCapsUseSamePromptsAndConfigWithoutActivatingPolicy(){
        var gateway=mock(ModelGateway.class);
        var real=new ModelGateway("","","","http://127.0.0.1:11434/v1","fixture","");
        var identity=real.configurationIdentity("local");
        when(gateway.configurationIdentity("local")).thenReturn(identity);
        var limits=new ArrayList<Integer>();
        var prompts=new ArrayList<List<Map<String,String>>>();
        when(gateway.generateForConfiguration(eq("local"),same(identity),anyList(),anyInt())).thenAnswer(c->{
            int limit=c.getArgument(3);limits.add(limit);prompts.add(List.copyOf(c.getArgument(2)));
            return new ModelGateway.Answer("secret-answer",limit==64?20L:30L,10L,10L,"stop",2);
        });
        var request=new BudgetPolicyExperiment.Request(id,"local","question","secret-answer",true);
        BudgetPolicyExperiment.validate(request);
        var result=BudgetPolicyExperiment.run(gateway,policy,request,true);
        assertEquals(List.of(64,512),limits);
        assertEquals(prompts.getFirst(),prompts.getLast());
        assertTrue(prompts.stream().flatMap(List::stream).noneMatch(m->m.get("content").contains("secret-answer")));
        assertEquals("CANDIDATE_FIRST",result.order());assertEquals("OBSERVED_PAIR",result.status());
        assertTrue(result.baseline().passed());assertTrue(result.candidate().passed());
        assertEquals(-10L,result.tokenDelta());assertEquals(50L,result.totalTokens());
        verify(gateway,times(2)).generateForConfiguration(eq("local"),same(identity),anyList(),anyInt());
    }
    @Test void truncationIsAnObservedFailureAndMissingUsageIsUnknown(){
        var gateway=mock(ModelGateway.class);
        var real=new ModelGateway("","","","http://127.0.0.1:11434/v1","fixture","");
        var identity=real.configurationIdentity("local");
        when(gateway.configurationIdentity("local")).thenReturn(identity);
        when(gateway.generateForConfiguration(eq("local"),same(identity),anyList(),eq(512))).thenReturn(new ModelGateway.Answer("a",20L,10L,10L,"stop",1));
        when(gateway.generateForConfiguration(eq("local"),same(identity),anyList(),eq(64))).thenReturn(new ModelGateway.Answer("a",null,null,64L,"length",1));
        var result=BudgetPolicyExperiment.run(gateway,policy,new BudgetPolicyExperiment.Request(id,"local","q","a",true),false);
        assertEquals("OBSERVED_PAIR",result.status());assertTrue(result.baseline().passed());assertFalse(result.candidate().passed());
        assertNull(result.tokenDelta());assertNull(result.totalTokens());
        assertEquals("INCOMPLETE_OUTPUT",result.candidate().outcome());
    }
    @Test void explicitConsentAndValidModelIdRequired(){
        assertThrows(ResponseStatusException.class,()->BudgetPolicyExperiment.validate(new BudgetPolicyExperiment.Request(id,"local","q","a",false)));
        assertThrows(ResponseStatusException.class,()->BudgetPolicyExperiment.validate(new BudgetPolicyExperiment.Request(id,"","q","a",true)));
    }

    @Test void corruptTruncatedOutputIsNotAnObservedPair(){
        var gateway=mock(ModelGateway.class);
        var real=new ModelGateway("","","","http://127.0.0.1:11434/v1","fixture","");
        var identity=real.configurationIdentity("local");
        when(gateway.configurationIdentity("local")).thenReturn(identity);
        when(gateway.generateForConfiguration(eq("local"),same(identity),anyList(),eq(512))).thenReturn(new ModelGateway.Answer("a",20L,10L,10L,"stop",1));
        when(gateway.generateForConfiguration(eq("local"),same(identity),anyList(),eq(64))).thenReturn(new ModelGateway.Answer("a"+(char)0,20L,10L,10L,"length",1));
        var report=BudgetPolicyExperiment.run(gateway,policy,new BudgetPolicyExperiment.Request(id,"local","q","a",true),false);
        assertEquals("INCONCLUSIVE",report.status());assertEquals("INVALID_ENCODING",report.candidate().outcome());assertEquals("",report.candidate().output());
    }
}
