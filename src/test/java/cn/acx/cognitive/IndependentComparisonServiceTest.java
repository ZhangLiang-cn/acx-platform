package cn.acx.cognitive;
import cn.acx.model.ModelGateway;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class IndependentComparisonServiceTest {
    private final ModelGateway gateway=mock(ModelGateway.class);
    private final Object a=new Object(),b=new Object();
    private final IndependentComparisonService service=new IndependentComparisonService(gateway);
    private IndependentComparisonService.Request request(boolean consent){
        return new IndependentComparisonService.Request("a","b","question",128,consent);
    }
    private void setup(){
        when(gateway.configurationIdentity("a")).thenReturn(a);
        when(gateway.configurationIdentity("b")).thenReturn(b);
    }
    @Test void blindComparisonDoesNotSendFirstAnswerToSecondModel(){
        setup();
        when(gateway.generateForConfiguration(eq("a"),same(a),anyList(),eq(128))).thenReturn(new ModelGateway.Answer("secret first answer",10L,8L,2L,"stop",1));
        when(gateway.generateForConfiguration(eq("b"),same(b),anyList(),eq(128))).thenAnswer(call->{
            List<Map<String,String>> messages=call.getArgument(2);
            assertTrue(messages.stream().noneMatch(m->m.get("content").contains("secret first answer")));
            return new ModelGateway.Answer("second answer",20L,15L,5L,"stop",2);
        });
        var r=service.compare(request(true));
        assertEquals("DIFFERENT_OUTPUT",r.status());
        assertEquals(30L,r.totalTokens());
        assertEquals(2,r.attemptedDispatches());
        verify(gateway,times(2)).generateForConfiguration(anyString(),any(),anyList(),eq(128));
    }
    @Test void identicalIncompleteOutputsNeverCountAsAgreement(){
        setup();
        when(gateway.generateForConfiguration(eq("a"),same(a),anyList(),eq(128))).thenReturn(new ModelGateway.Answer("same",10L,8L,2L,"length",1));
        when(gateway.generateForConfiguration(eq("b"),same(b),anyList(),eq(128))).thenReturn(new ModelGateway.Answer("same",null,null,null,"stop",2));
        var r=service.compare(request(true));
        assertEquals("INCONCLUSIVE",r.status());assertNull(r.totalTokens());
    }
    @Test void consentAndDistinctIdsAreRequiredBeforeAnyDispatch(){
        assertThrows(ResponseStatusException.class,()->service.compare(request(false)));
        assertThrows(ResponseStatusException.class,()->service.compare(new IndependentComparisonService.Request("a","a","question",128,true)));
        verifyNoInteractions(gateway);
    }
    @Test void exactAgreementIsNotAClaimOfCorrectness(){
        setup();
        when(gateway.generateForConfiguration(eq("a"),same(a),anyList(),eq(128))).thenReturn(new ModelGateway.Answer("wrong",10L,8L,2L,"stop",1));
        when(gateway.generateForConfiguration(eq("b"),same(b),anyList(),eq(128))).thenReturn(new ModelGateway.Answer(" wrong ",20L,15L,5L,"stop",2));
        assertEquals("EXACT_AGREEMENT",service.compare(request(true)).status());
    }
}
