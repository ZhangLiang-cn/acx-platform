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
    @Test void auditsSourceLabelsWithoutClaimingFactualVerification(){
        var refs=List.of(new CognitiveService.Reference("S1",UUID.randomUUID(),"KNOWLEDGE","a","source",0),new CognitiveService.Reference("S2",UUID.randomUUID(),"MEMORY","b","source",1));
        var result=CognitiveService.auditCitations("Claim [S1], repeat [S1], unknown [S9]",refs);
        assertEquals(List.of("S1"),result.recognized());
        assertEquals(List.of("S9"),result.unknown());
        assertEquals(List.of("S2"),result.unused());
        assertEquals(List.of("S1","S2"),CognitiveService.auditCitations(null,refs).unused());
        assertEquals(List.of("S1"),CognitiveService.auditCitations("[S1]",List.of()).unknown());
    }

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
        var response=service.run(new CognitiveService.Request("acx-auto","project question",List.of(),true,false,false,null,true));
        assertEquals("local",response.selectedModel());
        assertEquals(id,response.references().getFirst().id());
        verify(gateway).generate(eq("local"),argThat(messages->messages.stream().anyMatch(m->m.get("content").contains("known fact"))),eq(1024));
    }
    @Test void unconfirmedSharingIsRejectedBeforeRetrievalOrInference(){
        var gateway=mock(ModelGateway.class);
        var skills=mock(SkillRegistry.class);
        var context=mock(ContextStore.class);
        var health=mock(ModelHealthService.class);
        var service=new CognitiveService(gateway,skills,context,health);
        for(var scope:List.of(new boolean[]{true,false},new boolean[]{false,true},new boolean[]{true,true})){
            var error=assertThrows(org.springframework.web.server.ResponseStatusException.class,()->service.run(
                new CognitiveService.Request("local","question",List.of(),scope[0],scope[1],false,512,false)));
            assertEquals(400,error.getStatusCode().value());
        }
        verifyNoInteractions(gateway,skills,context,health);
    }
    @Test void combinedUsageNeverOverflows(){
        assertEquals(15L,CognitiveService.combineUsage(10L,5L));
        assertNull(CognitiveService.combineUsage(Long.MAX_VALUE,1L));
        assertNull(CognitiveService.combineUsage(1L,null));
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

    @Test void oversizedReviewPreservesOriginalWithoutExtraCall(){
        var gateway=mock(ModelGateway.class);
        String draft="答".repeat(25000);
        when(gateway.generate(eq("local"),anyList(),eq(1024))).thenReturn(new ModelGateway.Answer(draft,20L,10L,10L,"stop",1));
        var result=new CognitiveService(gateway,mock(SkillRegistry.class),mock(ContextStore.class),mock(ModelHealthService.class))
            .run(new CognitiveService.Request("local","question",List.of(),false,false,true));
        assertEquals("SKIPPED_BUDGET",result.reviewStatus());
        assertEquals(draft,result.content());
        assertEquals(20L,result.tokens());
        assertEquals(1,result.calls());
        assertEquals(24000,result.contextBudgetChars());
        verify(gateway,times(1)).generate(eq("local"),anyList(),eq(1024));
    }
    @Test void longUserRequestIsPreservedAndOversizedSkillIsSkipped(){
        var gateway=mock(ModelGateway.class);
        var registry=mock(SkillRegistry.class);
        String question="问".repeat(16000);
        when(registry.select(eq(question),anyList())).thenReturn(List.of(
            new SkillRegistry.Skill("large","大型技能","test","长".repeat(12000),true),
            new SkillRegistry.Skill("small","小型技能","test","简洁",true)));
        when(gateway.generate(eq("local"),anyList(),eq(1024))).thenReturn(new ModelGateway.Answer("ok",null,null,null,"stop",1));
        var result=new CognitiveService(gateway,registry,mock(ContextStore.class),mock(ModelHealthService.class))
            .run(new CognitiveService.Request("local",question,List.of(),false,false));
        assertEquals(List.of("small"),result.skills());
        assertTrue(result.contextChars()<=result.contextBudgetChars());
        verify(gateway).generate(eq("local"),argThat(ms->ms.stream().anyMatch(m->m.get("role").equals("user")&&m.get("content").equals(question))),eq(1024));
    }
}
