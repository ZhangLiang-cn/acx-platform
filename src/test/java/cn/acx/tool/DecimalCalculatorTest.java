package cn.acx.tool;

import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;

class DecimalCalculatorTest {
    @Test void exactDecimalArithmetic(){
        assertEquals("0.3",DecimalCalculator.calculate("ADD","0.1","0.2").value());
        assertEquals("-2.5",DecimalCalculator.calculate("SUBTRACT","1","3.5").value());
        assertEquals("4626",DecimalCalculator.calculate("MULTIPLY","128.50","36").value());
        assertEquals("0.125",DecimalCalculator.calculate("DIVIDE","1","8").value());
    }
    @Test void divisionUsesDecimal128(){
        var result=DecimalCalculator.calculate("DIVIDE","1","3");
        assertEquals(34,result.precision());
        assertEquals("HALF_EVEN",result.rounding());
        assertEquals("0."+"3".repeat(34),result.value());
    }
    @Test void unsupportedOperationsAndInvalidOperandsRejected(){
        assertThrows(ResponseStatusException.class,()->DecimalCalculator.calculate("DIVIDE","1","0"));
        assertThrows(ResponseStatusException.class,()->DecimalCalculator.calculate("POWER","2","3"));
        for(String value:new String[]{null,"","1e5","2+2","NaN","1".repeat(41),"1."+"0".repeat(31)})
            assertThrows(ResponseStatusException.class,()->DecimalCalculator.calculate("ADD",value,"1"));
    }
}
