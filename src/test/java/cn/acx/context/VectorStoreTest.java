package cn.acx.context;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class VectorStoreTest {
    @Test void roundTripFloatStorage(){
        var bytes=VectorStore.encode(new double[]{3,4});
        assertEquals(8,bytes.length);
        assertArrayEquals(new double[]{0.6,0.8},VectorStore.decode(bytes,2),1e-7);
    }
    @Test void rejectsCorruptStorage(){
        assertThrows(IllegalArgumentException.class,()->VectorStore.decode(new byte[3],1));
        assertThrows(IllegalArgumentException.class,()->VectorStore.decode(new byte[8],2));
        assertThrows(IllegalArgumentException.class,()->VectorStore.encode(new double[]{Double.POSITIVE_INFINITY}));
    }
}
