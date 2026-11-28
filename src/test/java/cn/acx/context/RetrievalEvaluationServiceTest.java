package cn.acx.context;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class RetrievalEvaluationServiceTest {
    private final UUID id=UUID.randomUUID();
    private ContextStore.Hit hit(int chunk){return new ContextStore.Hit(id,"KNOWLEDGE","fixture","source",chunk,"evidence "+chunk,1.0);}
    @Test void localEvaluationUsesRealReturnedEvidenceWithoutProviderCalls(){
        var context=mock(ContextStore.class);
        var hybrid=mock(HybridRetrievalService.class);
        when(context.candidates(true,false)).thenReturn(List.of(hit(0),hit(1)));
        when(context.search("question",true,false)).thenReturn(List.of(hit(1),hit(0)));
        var result=new RetrievalEvaluationService(context,hybrid).evaluate(new RetrievalEvaluationService.Request("question",true,false,List.of(new RetrievalEvaluationService.Label(id,0)),false,false));
        assertEquals(1,result.rows().size());
        assertEquals(0,result.embeddingCalls());
        assertEquals(0.2,result.rows().getFirst().metrics().precision(),1e-9);
        assertEquals(1.0,result.rows().getFirst().metrics().recall(),1e-9);
        assertEquals(0.5,result.rows().getFirst().metrics().mrr(),1e-9);
        verifyNoInteractions(hybrid);
    }
    @Test void comparisonRequiresConsentBeforeReadingData(){
        var context=mock(ContextStore.class);
        var hybrid=mock(HybridRetrievalService.class);
        var service=new RetrievalEvaluationService(context,hybrid);
        assertThrows(org.springframework.web.server.ResponseStatusException.class,()->service.evaluate(new RetrievalEvaluationService.Request("question",true,false,List.of(new RetrievalEvaluationService.Label(id,0)),true,false)));
        verifyNoInteractions(context,hybrid);
    }
    @Test void rejectsOutOfScopeAndDuplicateLabelsBeforeInference(){
        var context=mock(ContextStore.class);
        var hybrid=mock(HybridRetrievalService.class);
        when(context.candidates(true,false)).thenReturn(List.of(hit(0)));
        var service=new RetrievalEvaluationService(context,hybrid);
        var label=new RetrievalEvaluationService.Label(id,0);
        assertThrows(org.springframework.web.server.ResponseStatusException.class,()->service.evaluate(new RetrievalEvaluationService.Request("question",true,false,List.of(label,label),true,true)));
        assertThrows(org.springframework.web.server.ResponseStatusException.class,()->service.evaluate(new RetrievalEvaluationService.Request("question",true,false,List.of(new RetrievalEvaluationService.Label(id,9)),true,true)));
        verifyNoInteractions(hybrid);
        verify(context,never()).search(anyString(),anyBoolean(),anyBoolean());
    }
}
