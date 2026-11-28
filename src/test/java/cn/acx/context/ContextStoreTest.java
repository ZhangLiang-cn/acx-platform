package cn.acx.context;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ContextStoreTest {
    @Test void matchesChineseAndEnglishTerms(){
        var terms=ContextStore.terms("深圳供电 Java TEST");
        assertTrue(terms.contains("深圳"));
        assertTrue(terms.contains("供电"));
        assertTrue(terms.contains("java"));
        assertTrue(terms.contains("test"));
    }
    @Test void countsRepeatedTermsAcrossLanguages(){
        var counts=ContextStore.termCounts("深圳供电 深圳 Java JAVA");
        assertEquals(2,counts.get("深圳"));
        assertEquals(1,counts.get("供电"));
        assertEquals(2,counts.get("java"));
    }
    @Test void bm25SaturatesAndNormalizesLength(){
        assertEquals(0.0,ContextStore.bm25(0,100,100));
        assertTrue(ContextStore.bm25(3,100,100)>ContextStore.bm25(1,100,100));
        assertTrue(ContextStore.bm25(3,100,100)<3*ContextStore.bm25(1,100,100));
        assertTrue(ContextStore.bm25(2,50,100)>ContextStore.bm25(2,200,100));
    }
    @Test void chunkingOverlapsAndPreservesUnicode(){
        String text="甲".repeat(999)+"🚀"+"乙".repeat(1200);
        var chunks=ContextStore.split(text);
        assertEquals(3,chunks.size());
        assertTrue(chunks.getFirst().endsWith("🚀"));
        assertTrue(chunks.get(1).contains("🚀"));
        assertTrue(chunks.getLast().endsWith("乙"));
        assertTrue(chunks.stream().allMatch(x->x.codePointCount(0,x.length())<=1000));
    }
}
