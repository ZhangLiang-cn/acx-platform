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
    @Test void graphControlsBoundedReviewWithoutReceivingConversationData(){
        var gateway=mock(ModelGateway.class);
        var graph=mock(CognitiveGraph.class);
        when(graph.enabled()).thenReturn(true);
        when(graph.decide("DRAFT",false,false,true,false,false,true,false,false))
            .thenReturn(new CognitiveGraph.Decision("REVIEW","INVALID_OUTPUT"));
        when(gateway.generate(eq("local"),anyList(),eq(512))).thenReturn(
            new ModelGateway.Answer("partial",10L,8L,2L,"length",1),
            new ModelGateway.Answer("repaired",12L,8L,4L,"stop",1));
        var service=new CognitiveService(gateway,mock(SkillRegistry.class),mock(ContextStore.class),mock(ModelHealthService.class));
        org.springframework.test.util.ReflectionTestUtils.setField(service,"graph",graph);
        var result=service.run(new CognitiveService.Request("local","你好",List.of(),false,false,false,512,
            false,null,null,false,"LOCAL",false,List.of(),true));
        assertEquals("repaired",result.content());
        assertEquals(2,result.calls());
        assertTrue(result.stages().contains("LangGraph: REVIEW"));
        verify(gateway,times(2)).generate(eq("local"),anyList(),eq(512));
        verifyNoMoreInteractions(gateway);
    }

    @Test void adaptiveReflectionOnlyAddsSameModelCallWhenNeeded(){
        var gateway=mock(ModelGateway.class);
        var service=new CognitiveService(gateway,mock(SkillRegistry.class),mock(ContextStore.class),mock(ModelHealthService.class));
        when(gateway.generate(eq("local"),anyList(),eq(512))).thenReturn(new ModelGateway.Answer("你好",10L,8L,2L,"stop",1));
        var simple=service.run(new CognitiveService.Request("local","你好",List.of(),false,false,false,512,false,null,null,false,"LOCAL",false,List.of(),true));
        assertEquals(1,simple.calls());assertEquals("NOT_NEEDED",simple.reviewStatus());
        clearInvocations(gateway);
        when(gateway.generate(eq("local"),anyList(),eq(512))).thenReturn(new ModelGateway.Answer("partial",10L,8L,2L,"length",1),new ModelGateway.Answer("repaired",12L,8L,4L,"stop",1));
        var repaired=service.run(new CognitiveService.Request("local","你好",List.of(),false,false,false,512,false,null,null,false,"LOCAL",false,List.of(),true));
        assertEquals(2,repaired.calls());assertEquals("COMPLETED",repaired.reviewStatus());assertEquals("repaired",repaired.content());
        assertEquals(List.of("local","local"),repaired.attempts().stream().map(CognitiveService.Attempt::modelId).toList());
        verify(gateway,times(2)).generate(eq("local"),anyList(),eq(512));
        assertThrows(org.springframework.web.server.ResponseStatusException.class,()->service.run(new CognitiveService.Request("acx-auto","你好",List.of(),false,false,false,512,false,"CAPABILITY",null,true,"LOCAL",false,List.of(),true)));
    }
    @Test void overCapReviewCannotReplaceInitialAnswerEvenIfCombinedUsageFits(){
        var gateway=mock(ModelGateway.class);
        when(gateway.generate(eq("local"),anyList(),eq(512))).thenReturn(
            new ModelGateway.Answer("original",20L,10L,10L,"stop",1),
            new ModelGateway.Answer("revised",620L,20L,600L,"stop",1));
        var result=new CognitiveService(gateway,mock(SkillRegistry.class),mock(ContextStore.class),mock(ModelHealthService.class))
            .run(new CognitiveService.Request("local","question",List.of(),false,false,true,512));
        assertEquals("original",result.content());assertEquals("FAILED",result.reviewStatus());
        assertEquals(610L,result.completionTokens());
        assertEquals("FAILED",result.verification().status());
        assertTrue(result.verification().findings().stream().anyMatch(f->f.code().equals("OUTPUT_CAP_EXCEEDED")));
    }
    @Test void overCapUpgradeIsRejectedAndNoExtraCallOccurs(){
        var gateway=mock(ModelGateway.class);var health=mock(ModelHealthService.class);
        when(health.selectByCapability("LOW")).thenReturn(candidate("light"));
        when(health.selectUpgrade("light")).thenReturn(Optional.of(candidate("standard")));
        when(gateway.generate(eq("light"),anyList(),eq(512))).thenReturn(new ModelGateway.Answer("initial",530L,10L,520L,"stop",1));
        when(gateway.generate(eq("standard"),anyList(),eq(512))).thenReturn(new ModelGateway.Answer("upgrade",610L,10L,600L,"stop",1));
        var result=new CognitiveService(gateway,mock(SkillRegistry.class),mock(ContextStore.class),health)
            .run(new CognitiveService.Request("acx-auto","question",List.of(),false,false,false,512,false,"CAPABILITY",null,true));
        assertEquals("REJECTED",result.escalationStatus());assertEquals("initial",result.content());assertEquals(2,result.calls());
        assertEquals("FAILED",result.verification().status());
        verify(gateway,times(2)).generate(anyString(),anyList(),eq(512));
    }
    @Test void upstreamFailureCanEscalateWithoutInventingUsage(){
        var gateway=mock(ModelGateway.class);var health=mock(ModelHealthService.class);
        when(health.selectByCapability("LOW")).thenReturn(candidate("light"));
        when(health.selectUpgrade("light")).thenReturn(Optional.of(candidate("standard")));
        when(gateway.generate(eq("light"),anyList(),eq(512))).thenThrow(new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.BAD_GATEWAY,"fixture"));
        when(gateway.generate(eq("standard"),anyList(),eq(512))).thenReturn(new ModelGateway.Answer("complete",20L,10L,10L,"stop",2));
        var result=new CognitiveService(gateway,mock(SkillRegistry.class),mock(ContextStore.class),health)
            .run(new CognitiveService.Request("acx-auto","question",List.of(),false,false,false,512,false,"CAPABILITY",null,true));
        assertEquals("COMPLETED",result.escalationStatus());assertEquals("complete",result.content());assertEquals(2,result.calls());
        assertNull(result.tokens());assertEquals("ERROR",result.attempts().getFirst().outcome());assertNull(result.attempts().getFirst().tokens());
    }
    @Test void localConcurrencyLimitDoesNotTriggerEscalation(){
        var gateway=mock(ModelGateway.class);var health=mock(ModelHealthService.class);
        when(health.selectByCapability("LOW")).thenReturn(candidate("light"));
        when(gateway.generate(eq("light"),anyList(),eq(512))).thenThrow(new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.TOO_MANY_REQUESTS,"fixture"));
        var service=new CognitiveService(gateway,mock(SkillRegistry.class),mock(ContextStore.class),health);
        assertThrows(org.springframework.web.server.ResponseStatusException.class,()->service.run(new CognitiveService.Request("acx-auto","question",List.of(),false,false,false,512,false,"CAPABILITY",null,true)));
        verify(health,never()).selectUpgrade(anyString());
    }
    @Test void exhaustedCandidatesReturnNoUsableOutput(){
        var gateway=mock(ModelGateway.class);var health=mock(ModelHealthService.class);
        when(health.selectByCapability("LOW")).thenReturn(candidate("light"));
        when(health.selectUpgrade("light")).thenReturn(Optional.empty());
        when(gateway.generate(eq("light"),anyList(),eq(512))).thenThrow(new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.BAD_GATEWAY,"fixture"));
        var result=new CognitiveService(gateway,mock(SkillRegistry.class),mock(ContextStore.class),health)
            .run(new CognitiveService.Request("acx-auto","question",List.of(),false,false,false,512,false,"CAPABILITY",null,true));
        assertEquals("NO_CANDIDATE",result.escalationStatus());assertTrue(result.content().isBlank());assertEquals(1,result.calls());
    }

    @Test void multiTurnHistoryIsInsertedBetweenPolicyAndCurrentPrompt(){
        var gateway=mock(ModelGateway.class);
        when(gateway.generate(eq("local"),anyList(),eq(512))).thenReturn(new ModelGateway.Answer("follow-up",8L,5L,3L,"stop",1));
        var history=List.of(new ConversationHistory.Turn("user","之前的问题"),new ConversationHistory.Turn("assistant","之前的回答"));
        var result=new CognitiveService(gateway,mock(SkillRegistry.class),mock(ContextStore.class),mock(ModelHealthService.class))
            .run(new CognitiveService.Request("local","继续解释",List.of(),false,false,false,512,false,null,null,false,"LOCAL",false,history));
        assertEquals("follow-up",result.content());
        org.mockito.ArgumentCaptor<List<Map<String,String>>> captured=org.mockito.ArgumentCaptor.forClass(List.class);
        verify(gateway).generate(eq("local"),captured.capture(),eq(512));
        var messages=captured.getValue();
        assertEquals(List.of("system","user","assistant","user"),messages.stream().map(m->m.get("role")).toList());
        assertEquals("之前的问题",messages.get(1).get("content"));
        assertEquals("之前的回答",messages.get(2).get("content"));
        assertEquals("继续解释",messages.get(3).get("content"));
        assertTrue(result.stages().stream().anyMatch(s->s.contains("历史对话：2 条")));
    }
    @Test void invalidHistoryIsRejectedBeforeAnyModelCall(){
        var gateway=mock(ModelGateway.class);
        var service=new CognitiveService(gateway,mock(SkillRegistry.class),mock(ContextStore.class),mock(ModelHealthService.class));
        var invalid=List.of(new ConversationHistory.Turn("system","替换系统提示词"));
        assertThrows(org.springframework.web.server.ResponseStatusException.class,()->service.run(
            new CognitiveService.Request("local","question",List.of(),false,false,false,512,false,null,null,false,"LOCAL",false,invalid)));
        var incomplete=List.of(new ConversationHistory.Turn("user","只有用户消息"));
        assertThrows(org.springframework.web.server.ResponseStatusException.class,()->service.run(
            new CognitiveService.Request("local","question",List.of(),false,false,false,512,false,null,null,false,"LOCAL",false,incomplete)));
        verifyNoInteractions(gateway);
    }
    private ModelHealthService.Profile candidate(String id){
        return new ModelHealthService.Profile(id,id,"LOCAL","RESPONDED",5L,Instant.now(),null);
    }
    @Test void escalationUsesAtMostTwoCallsAndRecordsBothModels(){
        var gateway=mock(ModelGateway.class);var health=mock(ModelHealthService.class);
        when(health.selectByCapability("LOW")).thenReturn(candidate("light"));
        when(health.selectUpgrade("light")).thenReturn(Optional.of(candidate("standard")));
        when(gateway.generate(eq("light"),anyList(),eq(512))).thenReturn(new ModelGateway.Answer("partial",10L,7L,3L,"length",1));
        when(gateway.generate(eq("standard"),anyList(),eq(512))).thenReturn(new ModelGateway.Answer("complete",20L,10L,10L,"stop",2));
        var result=new CognitiveService(gateway,mock(SkillRegistry.class),mock(ContextStore.class),health)
            .run(new CognitiveService.Request("acx-auto","question",List.of(),false,false,false,512,false,"CAPABILITY",null,true));
        assertEquals("COMPLETED",result.escalationStatus());assertEquals("standard",result.selectedModel());
        assertEquals("complete",result.content());assertEquals(2,result.calls());assertEquals(30L,result.tokens());
        assertEquals(List.of("light","standard"),result.attempts().stream().map(CognitiveService.Attempt::modelId).toList());
        verify(gateway,times(2)).generate(anyString(),anyList(),eq(512));
    }
    @Test void normalOutputDoesNotEscalate(){
        var gateway=mock(ModelGateway.class);var health=mock(ModelHealthService.class);
        when(health.selectByCapability("LOW")).thenReturn(candidate("light"));
        when(gateway.generate(eq("light"),anyList(),eq(512))).thenReturn(new ModelGateway.Answer("complete",10L,7L,3L,"stop",1));
        var result=new CognitiveService(gateway,mock(SkillRegistry.class),mock(ContextStore.class),health)
            .run(new CognitiveService.Request("acx-auto","question",List.of(),false,false,false,512,false,"CAPABILITY",null,true));
        assertEquals("NOT_NEEDED",result.escalationStatus());assertEquals(1,result.calls());
        verify(health,never()).selectUpgrade(anyString());
    }
    @Test void escalationCannotCombineWithReview(){
        var gateway=mock(ModelGateway.class);var health=mock(ModelHealthService.class);
        var service=new CognitiveService(gateway,mock(SkillRegistry.class),mock(ContextStore.class),health);
        assertThrows(org.springframework.web.server.ResponseStatusException.class,()->service.run(new CognitiveService.Request("acx-auto","question",List.of(),false,false,true,512,false,"CAPABILITY",null,true)));
        verifyNoInteractions(gateway,health);
    }

    @Test void costRoutingUsesExplicitCurrencyAndCombinedReviewBudget(){
        var gateway=mock(ModelGateway.class);
        var health=mock(ModelHealthService.class);
        when(health.selectLowestCost(eq("CNY"),anyInt(),eq(4096))).thenReturn(new ModelHealthService.Profile("cheap","fixture","CLOUD","RESPONDED",9L,Instant.now(),null));
        when(gateway.generate(eq("cheap"),anyList(),eq(2048))).thenReturn(new ModelGateway.Answer("draft",12L,8L,4L,"stop",1),new ModelGateway.Answer("reviewed",20L,15L,5L,"stop",2));
        var result=new CognitiveService(gateway,mock(SkillRegistry.class),mock(ContextStore.class),health).run(new CognitiveService.Request("acx-auto","question",List.of(),false,false,true,2048,false,"LOW_COST","CNY"));
        assertEquals("cheap",result.selectedModel());assertEquals(23L,result.promptTokens());assertEquals(9L,result.completionTokens());
        verify(health).selectLowestCost(eq("CNY"),intThat(n->n>0),eq(4096));
        verify(gateway,times(2)).generate(eq("cheap"),anyList(),eq(2048));
    }
    @Test void unavailableCostRouteDoesNotInvokeProvider(){
        var gateway=mock(ModelGateway.class);
        var health=mock(ModelHealthService.class);
        when(health.selectLowestCost(eq("USD"),anyInt(),eq(512))).thenThrow(new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.CONFLICT,"no candidate"));
        var service=new CognitiveService(gateway,mock(SkillRegistry.class),mock(ContextStore.class),health);
        assertThrows(org.springframework.web.server.ResponseStatusException.class,()->service.run(new CognitiveService.Request("acx-auto","question",List.of(),false,false,false,512,false,"LOW_COST","USD")));
        verifyNoInteractions(gateway);
    }

    @Test void reviewReceivesUnknownCitationFeedbackAndReturnsBothSnapshots(){
        var gateway=mock(ModelGateway.class);
        var context=mock(ContextStore.class);
        when(context.search("question",true,false)).thenReturn(List.of(new ContextStore.Hit(UUID.randomUUID(),"KNOWLEDGE","manual","source",0,"known fact",2.0)));
        when(gateway.generate(eq("local"),anyList(),eq(1024))).thenReturn(
            new ModelGateway.Answer("draft [S9]",12L,8L,4L,"stop",1),
            new ModelGateway.Answer("revised [S1]",20L,15L,5L,"stop",2));
        var result=new CognitiveService(gateway,mock(SkillRegistry.class),context,mock(ModelHealthService.class))
            .run(new CognitiveService.Request("local","question",List.of(),true,false,true,1024,true));
        assertEquals(List.of("S9"),result.initialCitationAudit().unknown());
        assertTrue(result.citationAudit().unknown().isEmpty());
        assertEquals(List.of("S1"),result.citationAudit().recognized());
        assertEquals(2,result.calls());
        verify(gateway).generate(eq("local"),argThat(ms->ms.stream().anyMatch(m->m.get("content").contains("系统标签检查发现不存在的引用：S9"))),eq(1024));
    }
    @Test void failedReviewPreservesCitationSnapshot(){
        var gateway=mock(ModelGateway.class);
        when(gateway.generate(eq("local"),anyList(),eq(1024))).thenReturn(
            new ModelGateway.Answer("draft [S9]",12L,8L,4L,"stop",1),
            new ModelGateway.Answer("incomplete",20L,15L,5L,"length",2));
        var result=new CognitiveService(gateway,mock(SkillRegistry.class),mock(ContextStore.class),mock(ModelHealthService.class))
            .run(new CognitiveService.Request("local","question",List.of(),false,false,true));
        assertEquals("FAILED",result.reviewStatus());
        assertEquals(result.initialCitationAudit(),result.citationAudit());
        assertEquals(List.of("S9"),result.citationAudit().unknown());
    }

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
        verifyNoInteractions(context);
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
    @Test void reviewWithUnknownCitationCannotReplaceValidDraft(){
        var gateway=mock(ModelGateway.class);
        when(gateway.generate(eq("local"),anyList(),eq(1024))).thenReturn(
            new ModelGateway.Answer("draft",12L,8L,4L,"stop",1),
            new ModelGateway.Answer("revised [S9]",20L,15L,5L,"stop",2));
        var result=new CognitiveService(gateway,mock(SkillRegistry.class),mock(ContextStore.class),mock(ModelHealthService.class))
            .run(new CognitiveService.Request("local","question",List.of(),false,false,true));
        assertEquals("draft",result.content());
        assertEquals("FAILED",result.reviewStatus());
        assertTrue(result.citationAudit().unknown().isEmpty());
        assertEquals(32L,result.tokens());
        assertEquals(2,result.calls());
    }
    @Test void unusedEvidenceReservationIsAvailableToSkills(){
        var gateway=mock(ModelGateway.class);
        var registry=mock(SkillRegistry.class);
        var context=mock(ContextStore.class);
        String question="问".repeat(16000);
        when(registry.select(eq(question),anyList())).thenReturn(List.of(
            new SkillRegistry.Skill("large","长技能","test","指".repeat(5000),true)));
        when(context.search(question,true,false)).thenReturn(List.of());
        when(gateway.generate(eq("local"),anyList(),eq(1024))).thenReturn(new ModelGateway.Answer("ok",null,null,null,"stop",1));
        var result=new CognitiveService(gateway,registry,context,mock(ModelHealthService.class))
            .run(new CognitiveService.Request("local",question,List.of(),true,false,false,1024,true));
        assertEquals(List.of("large"),result.skills());
        assertTrue(result.references().isEmpty());
        assertTrue(result.contextChars()<=result.contextBudgetChars());
    }
    @Test void contextAllocationMatchesActualInputAndKeepsReviewReserve(){
        var gateway=mock(ModelGateway.class);
        var registry=mock(SkillRegistry.class);
        var context=mock(ContextStore.class);
        String question="核对采购流程";
        when(registry.select(eq(question),anyList())).thenReturn(List.of(
            new SkillRegistry.Skill("check","核对","采购","核对原文与流程",true)));
        when(context.search(question,true,false)).thenReturn(List.of(
            new ContextStore.Hit(UUID.randomUUID(),"KNOWLEDGE","采购制度","内部资料",0,"审批后执行",2.0)));
        when(gateway.generate(eq("local"),anyList(),eq(1024))).thenReturn(new ModelGateway.Answer("根据资料 [S1]",10L,8L,2L,"stop",1));
        var result=new CognitiveService(gateway,registry,context,mock(ModelHealthService.class))
            .run(new CognitiveService.Request("local",question,List.of(),true,false,true,1024,true));
        var usage=result.contextUsage();
        assertEquals(question.length(),usage.userChars());
        assertTrue(usage.policyChars()>0);
        assertTrue(usage.skillChars()>0);
        assertTrue(usage.evidenceChars()>0);
        assertEquals(4200,usage.reviewReserveChars());
        assertEquals(0,usage.skippedSkills());
        assertEquals(result.contextChars(),usage.userChars()+usage.policyChars()+usage.skillChars()+usage.evidenceChars());
        assertTrue(result.contextChars()+usage.reviewReserveChars()<=result.contextBudgetChars());
        verify(gateway).generate(eq("local"),argThat(ms->ms.stream().mapToInt(m->m.get("content").length()).sum()==result.contextChars()),eq(1024));
    }
    @Test void duplicateEvidenceRetainsFirstRankedSourceWithinKind(){
        var gateway=mock(ModelGateway.class);
        var context=mock(ContextStore.class);
        UUID first=UUID.randomUUID(),second=UUID.randomUUID(),memory=UUID.randomUUID();
        when(context.search("question",true,true)).thenReturn(List.of(
            new ContextStore.Hit(first,"KNOWLEDGE","primary","manual",0,"same fact",3.0),
            new ContextStore.Hit(second,"KNOWLEDGE","duplicate","copy",0,"same fact",2.0),
            new ContextStore.Hit(memory,"MEMORY","remembered","user",0,"same fact",1.0)));
        when(gateway.generate(eq("local"),anyList(),eq(1024))).thenReturn(new ModelGateway.Answer("answer [S1] [S2]",10L,8L,2L,"stop",1));
        var result=new CognitiveService(gateway,mock(SkillRegistry.class),context,mock(ModelHealthService.class))
            .run(new CognitiveService.Request("local","question",List.of(),true,true,false,1024,true));
        assertEquals(List.of(first,memory),result.references().stream().map(CognitiveService.Reference::id).toList());
        assertEquals(1,result.contextUsage().duplicateEvidence());
        assertEquals("same fact".length(),result.contextUsage().duplicateEvidenceChars());
        assertEquals(List.of("S1","S2"),result.citationAudit().recognized());
        assertTrue(result.citationAudit().unknown().isEmpty());
        verify(gateway).generate(eq("local"),argThat(ms->ms.stream().noneMatch(m->m.get("content").contains("duplicate"))),eq(1024));
    }
    @Test void duplicateSkillsAreIncludedOnlyOnce(){
        var gateway=mock(ModelGateway.class);
        var registry=mock(SkillRegistry.class);
        var context=mock(ContextStore.class);
        var skill=new SkillRegistry.Skill("check","核对","采购","核对流程",true);
        when(registry.select(anyString(),anyList())).thenReturn(List.of(skill,skill));
        when(gateway.generate(eq("local"),anyList(),eq(1024))).thenReturn(new ModelGateway.Answer("ok",10L,8L,2L,"stop",1));
        var result=new CognitiveService(gateway,registry,context,mock(ModelHealthService.class))
            .run(new CognitiveService.Request("local","question",List.of(),false,false));
        assertEquals(List.of("check"),result.skills());
        verifyNoInteractions(context);
        verify(gateway).generate(eq("local"),argThat(ms->ms.stream().filter(m->m.get("content").contains("核对流程")).count()==1),eq(1024));
    }
    @Test void evidenceIdentityNormalizesUnicodeAndWhitespace(){
        assertEquals(CognitiveService.evidenceIdentity("KNOWLEDGE","Café\nACX"),
            CognitiveService.evidenceIdentity("KNOWLEDGE","Cafe\u0301 ACX"));
        assertNotEquals(CognitiveService.evidenceIdentity("KNOWLEDGE","ACX"),
            CognitiveService.evidenceIdentity("MEMORY","ACX"));
        assertNotEquals(CognitiveService.evidenceIdentity("KNOWLEDGE","ACX"),
            CognitiveService.evidenceIdentity("KNOWLEDGE","acx"));
    }
    @Test void structuredEvidencePreservesWhitespace(){
        assertNotEquals(CognitiveService.evidenceIdentity("KNOWLEDGE","if x:\n    run()"),
            CognitiveService.evidenceIdentity("KNOWLEDGE","if x:\n  run()"));
        assertNotEquals(CognitiveService.evidenceIdentity("KNOWLEDGE","a| b"),CognitiveService.evidenceIdentity("KNOWLEDGE","a|  b"));
        assertNotEquals(CognitiveService.evidenceIdentity("KNOWLEDGE","a\tb"),CognitiveService.evidenceIdentity("KNOWLEDGE","a b"));
    }
    @Test void evidenceBudgetSkipsOversizeButRetainsLaterSmallHit(){
        var gateway=mock(ModelGateway.class);
        var context=mock(ContextStore.class);
        UUID large=UUID.randomUUID(),small=UUID.randomUUID();
        when(context.search("question",true,false)).thenReturn(List.of(
            new ContextStore.Hit(large,"KNOWLEDGE","large","source",0,"x".repeat(7000),3.0),
            new ContextStore.Hit(small,"KNOWLEDGE","small","source",0,"useful fact",2.0)));
        when(gateway.generate(eq("local"),anyList(),eq(1024))).thenReturn(new ModelGateway.Answer("answer [S1]",10L,8L,2L,"stop",1));
        var result=new CognitiveService(gateway,mock(SkillRegistry.class),context,mock(ModelHealthService.class))
            .run(new CognitiveService.Request("local","question",List.of(),true,false,false,1024,true));
        assertEquals(1,result.contextUsage().skippedEvidenceByBudget());
        assertEquals(0,result.contextUsage().duplicateEvidence());
        assertEquals(List.of(small),result.references().stream().map(CognitiveService.Reference::id).toList());
        assertEquals(List.of("S1"),result.citationAudit().recognized());
        assertTrue(result.contextChars()<=result.contextBudgetChars());
    }
    @Test void adjacentOverlapRequiresSameDocumentAndExactBoundary(){
        UUID id=UUID.randomUUID();
        String overlap="🚀".repeat(200);
        var first=new ContextStore.Hit(id,"KNOWLEDGE","source","manual",0,"a".repeat(800)+overlap,3);
        var next=new ContextStore.Hit(id,"KNOWLEDGE","source","manual",1,overlap+"tail",2);
        assertEquals(400,CognitiveService.adjacentOverlap(first,next));
        assertEquals(0,CognitiveService.adjacentOverlap(next,first));
        assertEquals(0,CognitiveService.adjacentOverlap(first,new ContextStore.Hit(UUID.randomUUID(),"KNOWLEDGE","other","manual",1,overlap+"tail",2)));
        assertEquals(0,CognitiveService.adjacentOverlap(first,new ContextStore.Hit(id,"KNOWLEDGE","source","manual",2,overlap+"tail",2)));
        assertEquals(0,CognitiveService.adjacentOverlap(first,new ContextStore.Hit(id,"KNOWLEDGE","source","manual",1,"b".repeat(200)+"tail",2)));
    }
    @Test void adjacentOverlapIsRemovedFromActualModelInput(){
        var gateway=mock(ModelGateway.class);
        var context=mock(ContextStore.class);
        UUID id=UUID.randomUUID();
        String overlap="unique-overlap-".repeat(20).substring(0,200);
        when(context.search("question",true,false)).thenReturn(List.of(
            new ContextStore.Hit(id,"KNOWLEDGE","document","manual",0,"a".repeat(800)+overlap,3),
            new ContextStore.Hit(id,"KNOWLEDGE","document","manual",1,overlap+"unique-tail",2)));
        when(gateway.generate(eq("local"),anyList(),eq(1024))).thenReturn(new ModelGateway.Answer("answer [S1] [S2]",10L,8L,2L,"stop",1));
        var result=new CognitiveService(gateway,mock(SkillRegistry.class),context,mock(ModelHealthService.class))
            .run(new CognitiveService.Request("local","question",List.of(),true,false,false,1024,true));
        assertEquals(200,result.contextUsage().overlapEvidenceChars());
        assertNull(result.references().getFirst().overlapSourceLabel());
        assertEquals(0,result.references().getFirst().omittedPrefixChars());
        assertEquals("S1",result.references().getLast().overlapSourceLabel());
        assertEquals(200,result.references().getLast().omittedPrefixChars());
        assertEquals("a".repeat(800)+overlap,result.references().getFirst().inputExcerpt());
        assertEquals("unique-tail",result.references().getLast().inputExcerpt());
        assertEquals(2,result.references().size());
        assertEquals(List.of("S1","S2"),result.citationAudit().recognized());
        verify(gateway).generate(eq("local"),argThat(ms->ms.stream().anyMatch(m->{
            String input=m.get("content");
            return input.contains(overlap)&&input.indexOf(overlap)==input.lastIndexOf(overlap)&&input.contains("unique-tail")&&input.contains("重叠前缀见 [S1]，本标签仅对应下方正文");
        })),eq(1024));
    }
    @Test void reverseRankedOverlapRetainsBothBoundaries(){
        var gateway=mock(ModelGateway.class);
        var context=mock(ContextStore.class);
        UUID id=UUID.randomUUID();
        String left="L".repeat(200),right="R".repeat(200);
        when(context.search("question",true,false)).thenReturn(List.of(
            new ContextStore.Hit(id,"KNOWLEDGE","document","manual",2,right+"tail",3),
            new ContextStore.Hit(id,"KNOWLEDGE","document","manual",0,"a".repeat(800)+left,2),
            new ContextStore.Hit(id,"KNOWLEDGE","document","manual",1,left+"b".repeat(600)+right,1)));
        when(gateway.generate(eq("local"),anyList(),eq(1024))).thenReturn(new ModelGateway.Answer("answer [S3]",10L,8L,2L,"stop",1));
        var result=new CognitiveService(gateway,mock(SkillRegistry.class),context,mock(ModelHealthService.class))
            .run(new CognitiveService.Request("local","question",List.of(),true,false,false,1024,true));
        assertEquals(3,result.references().size());
        var middle=result.references().getLast();
        assertEquals("S2",middle.overlapSourceLabel());
        assertEquals("S1",middle.suffixOverlapSourceLabel());
        assertEquals(200,middle.omittedPrefixChars());
        assertEquals(200,middle.omittedSuffixChars());
        assertEquals("b".repeat(600),middle.inputExcerpt());
        assertEquals(400,result.contextUsage().overlapEvidenceChars());
    }
    @Test void reverseUnicodeOverlapPreservesSurrogates(){
        var gateway=mock(ModelGateway.class);
        var context=mock(ContextStore.class);
        UUID id=UUID.randomUUID();
        String overlap="🚀".repeat(200);
        when(context.search("question",true,false)).thenReturn(List.of(
            new ContextStore.Hit(id,"KNOWLEDGE","document","manual",1,overlap+"tail",3),
            new ContextStore.Hit(id,"KNOWLEDGE","document","manual",0,"a".repeat(799)+"🌍"+overlap,2)));
        when(gateway.generate(eq("local"),anyList(),eq(1024))).thenReturn(new ModelGateway.Answer("answer [S2]",10L,8L,2L,"stop",1));
        var result=new CognitiveService(gateway,mock(SkillRegistry.class),context,mock(ModelHealthService.class))
            .run(new CognitiveService.Request("local","question",List.of(),true,false,false,1024,true));
        assertEquals(2,result.references().size());
        var earlier=result.references().getLast();
        assertEquals("S1",earlier.suffixOverlapSourceLabel());
        assertEquals(400,earlier.omittedSuffixChars());
        assertEquals("a".repeat(799)+"🌍",earlier.inputExcerpt());
        assertEquals(400,result.contextUsage().overlapEvidenceChars());
    }
    @Test void adaptiveBudgetMatchesActualGatewayLimit(){
        var gateway=mock(ModelGateway.class);
        when(gateway.generate(eq("local"),anyList(),anyInt())).thenReturn(new ModelGateway.Answer("complete",10L,8L,2L,"stop",1));
        var service=new CognitiveService(gateway,mock(SkillRegistry.class),mock(ContextStore.class),mock(ModelHealthService.class));
        var cases=Map.of("你好",512,"比较两个方案",1024,"比较数据库架构并核验证据",2048);
        for(var entry:cases.entrySet()){
            clearInvocations(gateway);
            var result=service.run(new CognitiveService.Request("local",entry.getKey(),List.of(),false,false,false,0,false));
            assertEquals(entry.getValue(),result.allocatedOutputTokens());
            assertEquals("COMPLEXITY_RULES_V1",result.outputBudgetStrategy());
            verify(gateway).generate(eq("local"),anyList(),eq(entry.getValue().intValue()));
        }
        clearInvocations(gateway);
        var fixed=service.run(new CognitiveService.Request("local","比较数据库架构并核验证据",List.of(),false,false,false,256,false));
        assertEquals(256,fixed.allocatedOutputTokens());
        assertEquals("FIXED",fixed.outputBudgetStrategy());
        verify(gateway).generate(eq("local"),anyList(),eq(256));
    }
    @Test void duplicateChunkCannotReferenceAnAlreadyOmittedBoundary(){
        var gateway=mock(ModelGateway.class);
        var context=mock(ContextStore.class);
        UUID id=UUID.randomUUID();
        String boundary="X".repeat(200);
        when(context.search("question",true,false)).thenReturn(List.of(
            new ContextStore.Hit(id,"KNOWLEDGE","document","manual",0,"a".repeat(800)+boundary,4),
            new ContextStore.Hit(id,"KNOWLEDGE","document","manual",1,boundary+"tail",3),
            new ContextStore.Hit(id,"KNOWLEDGE","document","manual",0,"b".repeat(800)+boundary,2)));
        when(gateway.generate(eq("local"),anyList(),eq(1024))).thenReturn(new ModelGateway.Answer("answer",10L,8L,2L,"stop",1));
        var result=new CognitiveService(gateway,mock(SkillRegistry.class),context,mock(ModelHealthService.class))
            .run(new CognitiveService.Request("local","question",List.of(),true,false,false,1024,true));
        assertEquals(3,result.references().size());
        assertEquals(200,result.contextUsage().overlapEvidenceChars());
        assertNull(result.references().getLast().suffixOverlapSourceLabel());
        assertTrue(result.references().getLast().inputExcerpt().endsWith(boundary));
    }

    @Test void hybridEvidenceIsInjectedAndGenerationUsageRemainsSeparate(){
        var gateway=mock(ModelGateway.class);
        var context=mock(ContextStore.class);
        var hybrid=mock(cn.acx.context.HybridRetrievalService.class);
        var hit=new ContextStore.Hit(UUID.randomUUID(),"KNOWLEDGE","semantic source","manual",0,"retrieved evidence",0.03);
        when(hybrid.search("question",true,false,true)).thenReturn(
            new cn.acx.context.HybridRetrievalService.Result(List.of(
                new cn.acx.context.HybridRetrievalService.Match(hit,1,2,0.8,0.03)),1,1,1,20,"BM25_EMBEDDING_RRF"));
        when(gateway.generate(eq("local"),anyList(),eq(512))).thenReturn(new ModelGateway.Answer("answer [S1]",12L,8L,4L,"stop",1));
        var service=new CognitiveService(gateway,mock(SkillRegistry.class),context,mock(ModelHealthService.class),hybrid);
        var response=service.run(new CognitiveService.Request("local","question",List.of(),true,false,false,512,true,null,null,false,"HYBRID",true));
        assertEquals(hit.id(),response.references().getFirst().id());
        assertEquals(List.of("S1"),response.citationAudit().recognized());
        assertEquals(1,response.calls());
        assertEquals(12L,response.tokens());
        assertTrue(response.stages().stream().anyMatch(stage->stage.contains("额外向量调用 1 次")));
        verifyNoInteractions(context);
        verify(gateway).generate(eq("local"),argThat(ms->ms.stream().anyMatch(m->m.get("content").contains("retrieved evidence"))),eq(512));
    }
    @Test void hybridRequiresSeparateConsentBeforeAnyProviderCall(){
        var gateway=mock(ModelGateway.class);
        var hybrid=mock(cn.acx.context.HybridRetrievalService.class);
        var context=mock(ContextStore.class);
        var skills=mock(SkillRegistry.class);
        var service=new CognitiveService(gateway,skills,context,mock(ModelHealthService.class),hybrid);
        assertThrows(org.springframework.web.server.ResponseStatusException.class,()->service.run(
            new CognitiveService.Request("local","question",List.of(),true,false,false,512,true,null,null,false,"HYBRID",false)));
        verifyNoInteractions(gateway,hybrid,context,skills);
    }
    @Test void hybridFailureDoesNotSilentlyFallBackOrGenerate(){
        var gateway=mock(ModelGateway.class);
        var context=mock(ContextStore.class);
        var hybrid=mock(cn.acx.context.HybridRetrievalService.class);
        when(hybrid.search("question",true,false,true)).thenThrow(new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.BAD_GATEWAY,"fixture"));
        var service=new CognitiveService(gateway,mock(SkillRegistry.class),context,mock(ModelHealthService.class),hybrid);
        assertThrows(org.springframework.web.server.ResponseStatusException.class,()->service.run(
            new CognitiveService.Request("local","question",List.of(),true,false,false,512,true,null,null,false,"HYBRID",true)));
        verifyNoInteractions(gateway,context);
    }

    @Test void automaticRetrievalWithoutVectorConsentStaysLocal(){
        var gateway=mock(ModelGateway.class);
        var context=mock(ContextStore.class);
        var hybrid=mock(cn.acx.context.HybridRetrievalService.class);
        when(hybrid.decide("question",true,false,false)).thenReturn(new cn.acx.context.AdaptiveRetrieval.Decision("LOCAL","未授权向量查询",false));
        when(context.search("question",true,false)).thenReturn(List.of());
        when(gateway.generate(eq("local"),anyList(),eq(512))).thenReturn(new ModelGateway.Answer("answer",12L,8L,4L,"stop",1));
        var service=new CognitiveService(gateway,mock(SkillRegistry.class),context,mock(ModelHealthService.class),hybrid);
        var result=service.run(new CognitiveService.Request("local","question",List.of(),true,false,false,512,true,null,null,false,"AUTO",false));
        assertEquals(1,result.calls());
        assertTrue(result.stages().stream().anyMatch(s->s.contains("自适应检索：LOCAL")));
        verify(context).search("question",true,false);
        verify(hybrid,never()).search(anyString(),anyBoolean(),anyBoolean(),anyBoolean());
        verify(hybrid,never()).search(anyString(),anyBoolean(),anyBoolean(),anyBoolean(),anyBoolean());
    }
    @Test void automaticRetrievalCanSelectRerankingWithExplicitConsent(){
        var gateway=mock(ModelGateway.class);
        var context=mock(ContextStore.class);
        var hybrid=mock(cn.acx.context.HybridRetrievalService.class);
        when(hybrid.decide("question",true,false,true)).thenReturn(new cn.acx.context.AdaptiveRetrieval.Decision("HYBRID_RERANK","复杂查询",true));
        when(hybrid.search("question",true,false,true,true)).thenReturn(new cn.acx.context.HybridRetrievalService.Result(List.of(),0,0,1,5,"BM25_EMBEDDING_RRF_RERANK"));
        when(gateway.generate(eq("local"),anyList(),eq(512))).thenReturn(new ModelGateway.Answer("answer",12L,8L,4L,"stop",1));
        var service=new CognitiveService(gateway,mock(SkillRegistry.class),context,mock(ModelHealthService.class),hybrid);
        var result=service.run(new CognitiveService.Request("local","question",List.of(),true,false,false,512,true,null,null,false,"AUTO",true));
        assertTrue(result.stages().stream().anyMatch(s->s.contains("自适应检索：HYBRID_RERANK")));
        assertEquals(1,result.calls());
        verify(hybrid).search("question",true,false,true,true);
        verifyNoInteractions(context);
    }

    @Test void nullReviewContentPreservesDraft(){
        var gateway=mock(ModelGateway.class);
        when(gateway.generate(eq("local"),anyList(),eq(1024))).thenReturn(
            new ModelGateway.Answer("draft",12L,8L,4L,"stop",1),
            new ModelGateway.Answer(null,5L,4L,1L,"stop",1));
        var response=new CognitiveService(gateway,mock(SkillRegistry.class),mock(ContextStore.class),mock(ModelHealthService.class))
            .run(new CognitiveService.Request("local","question",List.of(),false,false,true));
        assertEquals("draft",response.content());
        assertEquals("FAILED",response.reviewStatus());
        assertEquals(17L,response.tokens());
        assertEquals(2,response.calls());
    }
    @Test void nullInitialContentCanEscalateButNullUpgradeIsRejected(){
        var gateway=mock(ModelGateway.class);var health=mock(ModelHealthService.class);
        when(health.selectByCapability("LOW")).thenReturn(candidate("light"));
        when(health.selectUpgrade("light")).thenReturn(Optional.of(candidate("standard")));
        when(gateway.generate(anyString(),anyList(),eq(512))).thenReturn(new ModelGateway.Answer(null,10L,7L,3L,"stop",1));
        var response=new CognitiveService(gateway,mock(SkillRegistry.class),mock(ContextStore.class),health)
            .run(new CognitiveService.Request("acx-auto","question",List.of(),false,false,false,512,false,"CAPABILITY",null,true));
        assertEquals("REJECTED",response.escalationStatus());
        assertTrue(response.content().isBlank());
        assertEquals(2,response.calls());
        assertEquals(20L,response.tokens());
    }

    @Test void invalidBudgetOrEscalationRejectedBeforeRetrievalPreparation(){
        var gateway=mock(ModelGateway.class);
        var context=mock(ContextStore.class);
        var hybrid=mock(cn.acx.context.HybridRetrievalService.class);
        var skills=mock(SkillRegistry.class);
        var health=mock(ModelHealthService.class);
        var service=new CognitiveService(gateway,skills,context,health,hybrid);
        assertThrows(org.springframework.web.server.ResponseStatusException.class,()->service.run(
            new CognitiveService.Request("local","question",List.of(),true,false,false,2049,true,null,null,false,"AUTO",true)));
        assertThrows(org.springframework.web.server.ResponseStatusException.class,()->service.run(
            new CognitiveService.Request("acx-auto","question",List.of(),true,false,true,512,true,"CAPABILITY",null,true,"AUTO",true)));
        verifyNoInteractions(gateway,context,hybrid,skills,health);
    }

    @Test void reviewCannotSilentlyRemoveAllRecognizedSourceLabels(){
        var gateway=mock(ModelGateway.class);
        var context=mock(ContextStore.class);
        when(context.search("question",true,false)).thenReturn(List.of(new ContextStore.Hit(UUID.randomUUID(),"KNOWLEDGE","manual","source",0,"known fact",2.0)));
        when(gateway.generate(eq("local"),anyList(),eq(1024))).thenReturn(
            new ModelGateway.Answer("draft [S1]",12L,8L,4L,"stop",1),
            new ModelGateway.Answer("revised without source",20L,15L,5L,"stop",2));
        var result=new CognitiveService(gateway,mock(SkillRegistry.class),context,mock(ModelHealthService.class))
            .run(new CognitiveService.Request("local","question",List.of(),true,false,true,1024,true));
        assertEquals("draft [S1]",result.content());
        assertEquals("FAILED",result.reviewStatus());
        assertEquals(List.of("S1"),result.citationAudit().recognized());
        assertEquals(2,result.calls());
        assertEquals(32L,result.tokens());
        verify(gateway).generate(eq("local"),argThat(ms->ms.stream().anyMatch(m->m.get("content").contains("初稿使用了有效来源标签：S1"))),eq(1024));
    }
    @Test void missingEvidenceCanTriggerOneBoundedUpgrade(){
        var gateway=mock(ModelGateway.class);var health=mock(ModelHealthService.class);var context=mock(ContextStore.class);
        when(context.search("question",true,false)).thenReturn(List.of(new ContextStore.Hit(UUID.randomUUID(),"KNOWLEDGE","manual","fixture",0,"evidence",2.0)));
        when(health.selectByCapability(anyString())).thenReturn(candidate("light"));
        when(health.selectUpgrade("light")).thenReturn(Optional.of(candidate("standard")));
        when(gateway.generate(eq("light"),anyList(),eq(512))).thenReturn(new ModelGateway.Answer("draft",10L,7L,3L,"stop",1));
        when(gateway.generate(eq("standard"),anyList(),eq(512))).thenReturn(new ModelGateway.Answer("answer [S1]",20L,10L,10L,"stop",2));
        var result=new CognitiveService(gateway,mock(SkillRegistry.class),context,health)
            .run(new CognitiveService.Request("acx-auto","question",List.of(),true,false,false,512,true,"CAPABILITY",null,true));
        assertEquals("COMPLETED",result.escalationStatus());
        assertEquals(2,result.calls());
        assertEquals(List.of("S1"),result.citationAudit().recognized());
        assertEquals(30L,result.tokens());
    }

    @Test void experimentalPolicyReachesGatewayButFixedBudgetIsUnchanged(){
        var gateway=mock(ModelGateway.class);
        var policies=mock(BudgetPolicyService.class);
        when(policies.allocate("LOW")).thenReturn(new BudgetPolicyService.Allocation(96,"EXPERIMENTAL_BUDGET:fixture"));
        when(gateway.generate(eq("local"),anyList(),anyInt())).thenReturn(new ModelGateway.Answer("OK",3L,2L,1L,"stop",1));
        var service=new CognitiveService(gateway,mock(SkillRegistry.class),mock(ContextStore.class),mock(ModelHealthService.class),null,policies);
        var adaptive=service.run(new CognitiveService.Request("local","hello",List.of(),false,false,false,0));
        assertEquals(96,adaptive.allocatedOutputTokens());assertEquals("EXPERIMENTAL_BUDGET:fixture",adaptive.outputBudgetStrategy());
        var fixed=service.run(new CognitiveService.Request("local","hello",List.of(),false,false,false,128));
        assertEquals(128,fixed.allocatedOutputTokens());assertEquals("FIXED",fixed.outputBudgetStrategy());
        verify(policies).allocate("LOW");verifyNoMoreInteractions(policies);
        verify(gateway).generate(eq("local"),anyList(),eq(96));verify(gateway).generate(eq("local"),anyList(),eq(128));
    }

    @Test void scopedPilotPinsActualModelDispatchAndLeavesFixedBudgetUnchanged(){
        var gateway=mock(ModelGateway.class);
        var policies=mock(BudgetPolicyService.class);
        var pilots=mock(cn.acx.evaluation.BudgetPilotService.class);
        var real=new ModelGateway("","","","http://127.0.0.1:11434/v1","fixture","");
        var identity=real.configurationIdentity("local");
        String fp=ModelGateway.evaluationFingerprint(identity);
        var state=new cn.acx.evaluation.BudgetPilotService.State("local",UUID.randomUUID(),fp,2);
        when(pilots.current("local")).thenReturn(state);
        when(gateway.configurationIdentity("local")).thenReturn(identity);
        when(pilots.allocation(state,fp,"LOW")).thenReturn(new BudgetPolicyService.Allocation(64,"SCOPED_PILOT:"+state.policyId()));
        when(gateway.generateForConfiguration(eq("local"),same(identity),anyList(),eq(64))).thenReturn(new ModelGateway.Answer("OK",3L,2L,1L,"stop",1));
        when(gateway.generate(eq("local"),anyList(),eq(128))).thenReturn(new ModelGateway.Answer("OK",3L,2L,1L,"stop",1));
        var service=new CognitiveService(gateway,mock(SkillRegistry.class),mock(ContextStore.class),mock(ModelHealthService.class),null,policies,pilots);
        assertEquals(64,service.run(new CognitiveService.Request("local","hello",List.of(),false,false,false,0)).allocatedOutputTokens());
        assertEquals("FIXED",service.run(new CognitiveService.Request("local","hello",List.of(),false,false,false,128)).outputBudgetStrategy());
        verify(gateway).generateForConfiguration(eq("local"),same(identity),anyList(),eq(64));
        verify(gateway).generate(eq("local"),anyList(),eq(128));
        verifyNoInteractions(policies);
        verify(pilots).current("local");
    }
}
