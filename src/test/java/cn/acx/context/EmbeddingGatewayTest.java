package cn.acx.context;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class EmbeddingGatewayTest {
    @Test void decodesAndNormalizes(){
        var result=EmbeddingGateway.decode(Map.of("data",List.of(Map.of("index",0,"embedding",List.of(3,4)))),2);
        assertArrayEquals(new double[]{0.6,0.8},result,1e-12);
    }
    @Test void rejectsDimensionMismatchAndInvalidValues(){
        for(var values:List.of(List.of(1),List.of(0,0),List.of(Double.NaN,1),List.of("1","2"))){
            assertThrows(IllegalArgumentException.class,()->EmbeddingGateway.decode(Map.of("data",List.of(Map.of("index",0,"embedding",values))),2));
        }
    }
    @Test void disabledByDefaultAndNoCleartextCredentials(){
        var gateway=new EmbeddingGateway("","","",2);
        assertFalse(gateway.status().configured());
        assertThrows(IllegalArgumentException.class,()->new EmbeddingGateway("http://localhost:8080/v1","model","secret",2));
    }
}
