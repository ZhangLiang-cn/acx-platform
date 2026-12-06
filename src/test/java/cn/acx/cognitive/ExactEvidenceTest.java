package cn.acx.cognitive;

import cn.acx.context.ContextStore;
import cn.acx.model.ModelGateway;
import cn.acx.model.ModelHealthService;
import cn.acx.skill.SkillRegistry;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ExactEvidenceTest {
    private static final String ASK="Avalon 项目的质检复验期限是多少？只按已有业务资料作答。选项：A=17天；B=41天；C=未知。只回复选项字母。";
    private static final String EXCERPT="Avalon 项目的质检复验期限为 41天";
    private static ContextStore.ExactSource hit(String title,String body){
        return new ContextStore.ExactSource(UUID.randomUUID(),"KNOWLEDGE",title,"test",body);
    }
    private static CognitiveService.Request request(String msg,Boolean mode,boolean knowledge,boolean consent){
        return new CognitiveService.Request("local",msg,List.of(),knowledge,false,false,96,consent,
            "LOCAL_FIRST",null,false,"LOCAL",false,List.of(),false,mode);
    }
    @Test void returnsOnlyMatchedChoiceAndIndependentOriginalEvidence(){
        var candidate=hit("Avalon","其他条款。"+EXCERPT+"。");
        var result=ExactEvidence.verify(ASK,ExactEvidence.query(ASK).orElseThrow(),
            List.of(hit("Boreal","Boreal 项目的质检复验期限为 17天。"),candidate));
        assertEquals("B",result.answer());assertEquals(candidate,result.source());assertEquals(EXCERPT,result.excerpt());
    }
    @Test void unrelatedTitleOrFieldCannotSupplyAnswer(){
        var q=ExactEvidence.query(ASK).orElseThrow();
        var result=ExactEvidence.verify(ASK,q,List.of(
            hit("Avalon","Boreal 项目的质检复验期限为 41天。"),
            hit("Avalon","Avalon 项目的资料留存期限为 41天。"),
            hit("PrevAvalon","PrevAvalon 项目的质检复验期限为 41天。")));
        assertFalse(result.supported());assertEquals("C",result.answer());
    }
    @Test void conflictingValuesAndConditionalClaimsBothAbstain(){
        var q=ExactEvidence.query(ASK).orElseThrow();
        var valid=hit("Avalon",EXCERPT+"。");
        for(String conflicting:List.of("Avalon 项目的质检复验期限为 17天。","Avalon 项目的质检复验期限为 41天，但仅适用于试点。","若试点获批，Avalon 项目的质检复验期限为 41天。")){
            assertFalse(ExactEvidence.verify(ASK,q,List.of(valid,hit("Avalon",conflicting))).supported(),conflicting);
        }
    }
    @Test void parsesChineseSubjectAndReturnsNumericValueForOpenLookup(){
        String prompt="北桥合同的验收付款期限是多少？";
        var q=ExactEvidence.query(prompt).orElseThrow();
        assertEquals("北桥",q.subject());
        var normalized=ExactEvidence.verify(prompt,q,List.of(hit("北桥","北桥合同验收付款期限须在 ２９个工作日内完成。")));
        assertEquals("29个工作日",normalized.answer());
        assertTrue(normalized.supported());
    }
    @Test void recognizedAndUnknownPathsDoNotCallProvider(){
        var context=mock(ContextStore.class);var gateway=mock(ModelGateway.class);var skills=mock(SkillRegistry.class);
        var service=new CognitiveService(gateway,skills,context,mock(ModelHealthService.class));
        when(context.exactEvidenceCandidates("Avalon",true,false)).thenReturn(List.of(hit("Avalon",EXCERPT)));
        var exact=service.run(request(ASK,null,true,true));
        assertEquals("SUPPORTED_EXACT",exact.evidenceStatus());assertEquals("B",exact.content());assertEquals(0,exact.calls());
        assertEquals(EXCERPT,exact.references().getFirst().inputExcerpt());
        when(context.exactEvidenceCandidates("Avalon",true,false)).thenReturn(List.of(hit("Other","Other 项目的质检复验期限为 17天。")));
        var noEvidence=service.run(request(ASK,true,true,true));
        assertEquals("INSUFFICIENT_EVIDENCE",noEvidence.evidenceStatus());assertEquals("C",noEvidence.content());assertEquals(0,noEvidence.calls());
        assertEquals("REVIEW",noEvidence.verification().status());assertTrue(noEvidence.references().isEmpty());
        verifyNoInteractions(gateway,skills);
    }
    @Test void unsupportedQuestionAbstainsAndConsentStillRequired(){
        var context=mock(ContextStore.class);var gateway=mock(ModelGateway.class);
        var service=new CognitiveService(gateway,mock(SkillRegistry.class),context,mock(ModelHealthService.class));
        assertEquals("INSUFFICIENT_EVIDENCE",service.run(request("对比未来两季度风险并规划行动",true,true,true)).evidenceStatus());
        assertThrows(org.springframework.web.server.ResponseStatusException.class,()->service.run(request(ASK,true,true,false)));
        assertThrows(org.springframework.web.server.ResponseStatusException.class,()->service.run(request(ASK,true,false,true)));
        verifyNoInteractions(gateway,context);
    }
    @Test void completeSourcePreventsChunkBoundaryFromErasingQualifier(){
        var q=ExactEvidence.query(ASK).orElseThrow();
        var body="其他条款。".repeat(200)+EXCERPT+"，仅适用于试点。";
        assertFalse(ExactEvidence.verify(ASK,q,List.of(hit("Avalon",body))).supported());
        var longSource=ExactEvidence.verify(ASK,q,List.of(hit("Avalon","其他条款。".repeat(400)+EXCERPT+"。")));
        assertTrue(longSource.supported());assertTrue(longSource.chunk()>0);
    }
}
