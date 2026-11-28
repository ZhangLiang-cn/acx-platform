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
    @Test void missingUsageIsNotReportedAsZero(){
        assertEquals(12L,EvaluationService.add(5L,7L));
        assertNull(EvaluationService.add(5L,null));
        assertNull(EvaluationService.add(null,7L));
    }
    @Test void validationRejectsOversizedInput(){
        assertThrows(org.springframework.web.server.ResponseStatusException.class,
            ()->EvaluationService.validate("12345",4,"input"));
    }
}
