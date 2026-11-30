package cn.acx.context;
import cn.acx.model.ModelGateway;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;
class MemoryExtractionServiceTest {
    private ModelGateway.Answer answer(String text,String finish){return new ModelGateway.Answer(text,10L,8L,2L,finish,5);}
    @Test void selectedCandidatesAreVerbatimAndPreserveSourceLineNumbers(){
        var lines=MemoryExtractionService.lines("偏好 Java\n\n使用 PostgreSQL");
        var result=MemoryExtractionService.parse(answer("3,1","stop"),lines);
        assertEquals(List.of(new MemoryExtractionService.Candidate(3,"使用 PostgreSQL"),new MemoryExtractionService.Candidate(1,"偏好 Java")),result);
        assertEquals(List.of(),MemoryExtractionService.parse(answer("NONE","stop"),lines));
    }
    @Test void rejectsUntrustedNumbersDuplicatesProseAndTruncation(){
        var lines=MemoryExtractionService.lines("Java\n\nPostgreSQL");
        for(String text:List.of("2","4","1,1","1,","01","1, 3","1|Java","invented","0"))
            assertNull(MemoryExtractionService.parse(answer(text,"stop"),lines));
        assertNull(MemoryExtractionService.parse(answer("1","length"),lines));
        assertThrows(ResponseStatusException.class,()->MemoryExtractionService.lines("x".repeat(501)));
        assertThrows(ResponseStatusException.class,()->MemoryExtractionService.lines("x\n".repeat(61)));
    }
    @Test void consentAndInvalidInputNeverDispatch(){
        var gateway=mock(ModelGateway.class);
        var svc=new MemoryExtractionService(gateway);
        assertThrows(ResponseStatusException.class,()->svc.extract(new MemoryExtractionService.Request("local","private",false)));
        assertThrows(ResponseStatusException.class,()->svc.extract(new MemoryExtractionService.Request("local","x"+(char)0,true)));
        verifyNoInteractions(gateway);
    }
    @Test void onePinnedBoundedCallReturnsReviewOnlyAndPreservesUsage(){
        var gateway=mock(ModelGateway.class);
        var real=new ModelGateway("https://example.com/v1","fixture","key","","","");
        var identity=real.configurationIdentity("cloud");
        when(gateway.configurationIdentity("cloud")).thenReturn(identity);
        when(gateway.generateForConfiguration(eq("cloud"),same(identity),anyList(),eq(128))).thenReturn(answer("1","stop"),answer("fiction","stop"));
        var svc=new MemoryExtractionService(gateway);
        var req=new MemoryExtractionService.Request("cloud","偏好 Java",true);
        var report=svc.extract(req);
        assertEquals("REVIEW_REQUIRED",report.status());
        assertEquals("偏好 Java",report.candidates().getFirst().content());
        assertEquals(10L,report.tokens());assertEquals(1,report.dispatches());
        var invalid=svc.extract(req);
        assertEquals("INVALID_OUTPUT",invalid.status());assertTrue(invalid.candidates().isEmpty());
        assertEquals(10L,invalid.tokens());
        verify(gateway,times(2)).generateForConfiguration(eq("cloud"),same(identity),anyList(),eq(128));
        verify(gateway,times(2)).configurationIdentity("cloud");
        verifyNoMoreInteractions(gateway);
    }
}
