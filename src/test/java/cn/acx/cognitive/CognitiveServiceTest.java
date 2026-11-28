package cn.acx.cognitive;
import cn.acx.context.ContextStore;
import cn.acx.model.ModelGateway;
import cn.acx.model.ModelHealthService;
import cn.acx.skill.SkillRegistry;
import org.junit.jupiter.api.Test;
import java.time.Instant;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class CognitiveServiceTest {
    @Test void includesActualRetrievedSourceOnlyWhenRequested(){
        var gateway=mock(ModelGateway.class);
        var skills=mock(SkillRegistry.class);
        var context=mock(ContextStore.class);
        var health=mock(ModelHealthService.class);
        var id=UUID.randomUUID();
        when(skills.select(anyString(),anyList())).thenReturn(List.of());
        when(context.search("project question",true,false)).thenReturn(List.of(
            new ContextStore.Hit(id,"KNOWLEDGE","project","manual",0,"known fact",2.0)));
        when(health.select()).thenReturn(new ModelHealthService.Profile("local","fixture","LOCAL","RESPONDED",1L,Instant.now(),null));
        when(gateway.generate(eq("local"),anyList(),eq(1024))).thenReturn(new ModelGateway.Answer("answer",10L,8L,2L,"stop",5));
        var service=new CognitiveService(gateway,skills,context,health);
        var response=service.run(new CognitiveService.Request("acx-auto","project question",List.of(),true,false));
        assertEquals("local",response.selectedModel());
        assertEquals(id,response.references().getFirst().id());
        verify(gateway).generate(eq("local"),argThat(messages->messages.stream().anyMatch(m->m.get("content").contains("known fact"))),eq(1024));
    }
    @Test void defaultContextOptOutDoesNotReturnSources(){
        var gateway=mock(ModelGateway.class);
        var skills=mock(SkillRegistry.class);
        var context=mock(ContextStore.class);
        var health=mock(ModelHealthService.class);
        when(skills.select(anyString(),anyList())).thenReturn(List.of());
        when(context.search("question",false,false)).thenReturn(List.of());
        when(gateway.generate(eq("cloud"),anyList(),eq(1024))).thenReturn(new ModelGateway.Answer("answer",null,null,null,"stop",1));
        var service=new CognitiveService(gateway,skills,context,health);
        var response=service.run(new CognitiveService.Request("cloud","question",List.of(),false,false));
        assertTrue(response.references().isEmpty());
        verify(context).search("question",false,false);
        verifyNoInteractions(health);
    }
    @Test void reviewReturnsRevisedAnswerAndCombinesUsage(){
        var gateway=mock(ModelGateway.class);
        var skills=mock(SkillRegistry.class);
        var context=mock(ContextStore.class);
        when(gateway.generate(eq("local"),anyList(),eq(1024))).thenReturn(
            new ModelGateway.Answer("draft",12L,8L,4L,"stop",1),
            new ModelGateway.Answer("revised",20L,15L,5L,"stop",2));
        var response=new CognitiveService(gateway,skills,context,mock(ModelHealthService.class))
            .run(new CognitiveService.Request("local","question",List.of(),false,false,true));
        assertEquals("revised",response.content());
        assertEquals("COMPLETED",response.reviewStatus());
        assertEquals(32L,response.tokens());
        assertEquals(2,response.calls());
        verify(gateway,times(2)).generate(eq("local"),anyList(),eq(1024));
    }
    @Test void failedReviewPreservesDraftAndUnknownUsage(){
        var gateway=mock(ModelGateway.class);
        when(gateway.generate(eq("local"),anyList(),eq(1024)))
            .thenReturn(new ModelGateway.Answer("draft",12L,8L,4L,"stop",1))
            .thenThrow(new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.BAD_GATEWAY,"fixture"));
        var response=new CognitiveService(gateway,mock(SkillRegistry.class),mock(ContextStore.class),mock(ModelHealthService.class))
            .run(new CognitiveService.Request("local","question",List.of(),false,false,true));
        assertEquals("draft",response.content());
        assertEquals("FAILED",response.reviewStatus());
        assertNull(response.tokens());
        assertEquals(2,response.calls());
    }
    @Test void blankReviewPreservesDraft(){
        var gateway=mock(ModelGateway.class);
        when(gateway.generate(eq("local"),anyList(),eq(1024))).thenReturn(
            new ModelGateway.Answer("draft",12L,8L,4L,"stop",1),
            new ModelGateway.Answer(" ",5L,4L,1L,"stop",1));
        var response=new CognitiveService(gateway,mock(SkillRegistry.class),mock(ContextStore.class),mock(ModelHealthService.class))
            .run(new CognitiveService.Request("local","question",List.of(),false,false,true));
        assertEquals("draft",response.content());
        assertEquals("FAILED",response.reviewStatus());
        assertEquals(17L,response.tokens());
    }
}
