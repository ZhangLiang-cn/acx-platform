package cn.acx.cognitive;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;
class DeterministicArithmeticTest {
    @Test void evaluatesExplicitExpressions(){
        assertEquals("0.3",DeterministicArithmetic.tryCalculate("0.1 + 0.2").orElseThrow().value());
        assertEquals("4113.92",DeterministicArithmetic.tryCalculate("计算：128.56 × 32").orElseThrow().value());
        assertEquals("-5",DeterministicArithmetic.tryCalculate("-2-3").orElseThrow().value());
        assertEquals("0.25",DeterministicArithmetic.tryCalculate("1÷4?").orElseThrow().value());
    }
    @Test void rejectsNonStandaloneTasks(){
        for(String input:new String[]{"1+2+3","请解释 1+2","1e3+2","1+2;run()","", "1".repeat(181)})
            assertTrue(DeterministicArithmetic.tryCalculate(input).isEmpty(),input);
        assertTrue(DeterministicArithmetic.tryCalculate(null).isEmpty());
    }
    @Test void divisionByZeroIsBadRequest(){
        assertEquals(400,assertThrows(ResponseStatusException.class,()->DeterministicArithmetic.tryCalculate("1/0")).getStatusCode().value());
    }
}
