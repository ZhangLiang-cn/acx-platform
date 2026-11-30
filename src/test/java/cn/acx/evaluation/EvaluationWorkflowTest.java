package cn.acx.evaluation;

import cn.acx.model.ModelGateway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class EvaluationWorkflowTest {
    @Test void correctionIsBoundedAndNeverReceivesExpectedAnswer() {
        ModelGateway gateway=mock(ModelGateway.class);
        when(gateway.modelName("local")).thenReturn("fixture");
        List<List<Map<String,String>>> requests=new ArrayList<>();
        when(gateway.generateForConfiguration(eq("local"),isNull(),anyList(),eq(512))).thenAnswer(call -> {
            List<Map<String,String>> messages=call.getArgument(2);
            requests.add(List.copyOf(messages));
            return new ModelGateway.Answer("wrong",10L,8L,2L,"stop",1);
        });
        var service=new EvaluationService(gateway,mock(JdbcTemplate.class),mock(TransactionTemplate.class));
        var run=service.run(new EvaluationService.Request("local","Find a hidden value","SECRET_EXPECTED_123"));
        assertEquals(6,requests.size());
        assertTrue(requests.stream().flatMap(List::stream).noneMatch(m->m.get("content").contains("SECRET_EXPECTED_123")));
        assertEquals(List.of(1,1,2,2),run.results().stream().map(EvaluationService.Result::calls).toList());
        assertEquals(20L,run.results().getLast().tokens());
        assertFalse(run.results().getLast().passed());
    }
    @Test void successfulFirstAttemptDoesNotTriggerCorrection(){
        ModelGateway gateway=mock(ModelGateway.class);
        when(gateway.modelName("local")).thenReturn("fixture");
        when(gateway.generateForConfiguration(eq("local"),isNull(),anyList(),eq(512))).thenReturn(new ModelGateway.Answer("OK",3L,2L,1L,"stop",1));
        var service=new EvaluationService(gateway,mock(JdbcTemplate.class),mock(TransactionTemplate.class));
        var run=service.run(new EvaluationService.Request("local","Answer OK","OK"));
        verify(gateway,times(5)).generateForConfiguration(eq("local"),isNull(),anyList(),eq(512));
        assertTrue(run.results().stream().allMatch(EvaluationService.Result::passed));
    }
    @Test void configuredBudgetAppliesToEveryCall(){
        ModelGateway gateway=mock(ModelGateway.class);
        when(gateway.modelName("local")).thenReturn("fixture");
        when(gateway.generateForConfiguration(eq("local"),isNull(),anyList(),eq(128))).thenReturn(new ModelGateway.Answer("OK",3L,2L,1L,"stop",1));
        var service=new EvaluationService(gateway,mock(JdbcTemplate.class),mock(TransactionTemplate.class));
        service.run(new EvaluationService.Request("local","Answer OK","OK",128));
        verify(gateway,times(5)).generateForConfiguration(eq("local"),isNull(),anyList(),eq(128));
        assertThrows(org.springframework.web.server.ResponseStatusException.class,()->service.run(new EvaluationService.Request("local","Answer OK","OK",513)));
        verify(gateway,times(1)).modelName("local");
        verify(gateway).configurationIdentity("local");
        verifyNoMoreInteractions(gateway);
    }
    @Test void configurationChangeInvalidatesRemainingCalls(){
        var gateway=mock(ModelGateway.class);
        var identity=new Object();
        when(gateway.modelName("local")).thenReturn("fixture");
        when(gateway.configurationIdentity("local")).thenReturn(identity);
        when(gateway.generateForConfiguration(eq("local"),same(identity),anyList(),eq(512)))
            .thenReturn(new ModelGateway.Answer("OK",3L,2L,1L,"stop",1))
            .thenThrow(new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.CONFLICT,"配置已变化"));
        var service=new EvaluationService(gateway,mock(JdbcTemplate.class),mock(TransactionTemplate.class));
        var run=service.run(new EvaluationService.Request("local","Answer OK","OK"));
        assertTrue(run.results().getFirst().passed());
        assertTrue(run.results().stream().skip(1).allMatch(result->!result.passed()&&result.errorCode()!=null));
        assertTrue(run.results().stream().skip(1).allMatch(result->result.calls()==0&&Long.valueOf(0).equals(result.tokens())));
        verify(gateway,never()).generate(anyString(),anyList(),anyInt());
    }

    @Test void statusExceptionWithoutReasonStillProducesAnErrorRecord(){
        var gateway=mock(ModelGateway.class);
        when(gateway.modelName("local")).thenReturn("fixture");
        when(gateway.generateForConfiguration(eq("local"),isNull(),anyList(),eq(512)))
            .thenThrow(new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.BAD_GATEWAY));
        var service=new EvaluationService(gateway,mock(JdbcTemplate.class),mock(TransactionTemplate.class));
        var run=service.run(new EvaluationService.Request("local","question","answer"));
        assertEquals(4,run.results().size());
        assertTrue(run.results().stream().allMatch(r->!r.passed()&&r.errorCode()!=null&&r.errorCode().contains("502")&&r.tokens()==null));
    }
}
