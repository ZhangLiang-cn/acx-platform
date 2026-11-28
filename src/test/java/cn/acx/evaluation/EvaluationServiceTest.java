package cn.acx.evaluation;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class EvaluationServiceTest {
    @Test void exactAnswerDoesNotAcceptExplanations(){
        assertTrue(EvaluationService.matches(" 42\n","42"));
        assertFalse(EvaluationService.matches("Answer: 42","42"));
        assertFalse(EvaluationService.matches("43","42"));
        assertFalse(EvaluationService.matches(null,"42"));
    }
    @Test void incompleteOutputsCannotPassExactEvaluation(){
        assertFalse(EvaluationService.completeMatch(new cn.acx.model.ModelGateway.Answer("42",10L,5L,5L,"length",1),"42"));
        assertFalse(EvaluationService.completeMatch(new cn.acx.model.ModelGateway.Answer("42",10L,5L,5L,"content_filter",1),"42"));
        assertTrue(EvaluationService.completeMatch(new cn.acx.model.ModelGateway.Answer("42",10L,5L,5L,"stop",1),"42"));
        assertFalse(EvaluationService.completeMatch(new cn.acx.model.ModelGateway.Answer("42",10L,5L,5L,null,1),"42"));
        assertFalse(EvaluationService.completeMatch(new cn.acx.model.ModelGateway.Answer("42",10L,5L,5L," ",1),"42"));
        assertNotNull(EvaluationService.incompleteReason(new cn.acx.model.ModelGateway.Answer(" ",null,null,null,null,1)));
    }
    @Test void missingUsageIsNotReportedAsZero(){
        assertEquals(12L,EvaluationService.add(5L,7L));
        assertNull(EvaluationService.add(5L,null));
        assertNull(EvaluationService.add(null,7L));
        assertNull(EvaluationService.add(Long.MAX_VALUE,1L));
        assertNull(EvaluationService.add(-1L,7L));
        assertEquals(Long.MAX_VALUE,EvaluationService.add(Long.MAX_VALUE,0L));
    }
    @Test void validationRejectsOversizedInput(){
        assertThrows(org.springframework.web.server.ResponseStatusException.class,
            ()->EvaluationService.validate("12345",4,"input"));
    }
}
