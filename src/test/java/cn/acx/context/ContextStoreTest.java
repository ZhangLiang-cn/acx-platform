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
