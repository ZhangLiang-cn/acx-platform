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
    @Test void duplicateContentDoesNotConsumeRetrievalSlots(){
        var hits=new java.util.ArrayList<ContextStore.Hit>();
        for(int i=0;i<6;i++)hits.add(new ContextStore.Hit(java.util.UUID.randomUUID(),"KNOWLEDGE","copy "+i,"manual",0,"same content",10-i));
        var distinct=new ContextStore.Hit(java.util.UUID.randomUUID(),"KNOWLEDGE","distinct","manual",0,"different content",3);
        var memory=new ContextStore.Hit(java.util.UUID.randomUUID(),"MEMORY","memory","user",0,"same content",2);
        hits.add(distinct);hits.add(memory);
        assertEquals(java.util.List.of(hits.getFirst(),distinct,memory),ContextStore.diversify(hits));
    }
    @Test void retrievalPreservesWhitespaceSensitiveChunks(){
        var first=new ContextStore.Hit(java.util.UUID.randomUUID(),"KNOWLEDGE","code","manual",0,"    run()",3);
        var second=new ContextStore.Hit(java.util.UUID.randomUUID(),"KNOWLEDGE","code","manual",0,"run()",2);
        var duplicate=new ContextStore.Hit(java.util.UUID.randomUUID(),"KNOWLEDGE","copy","manual",0,"    run()",1);
        var result=ContextStore.diversifyDetailed(java.util.List.of(first,second,duplicate));
        assertEquals(java.util.List.of(first,second),result.hits());
        assertEquals(1,result.duplicatesSkipped());
    }
    @Test void ranksExactPhraseAndExplainsCoverage(){
        var exact=new ContextStore.Hit(java.util.UUID.randomUUID(),"KNOWLEDGE","doc","manual",0,"深圳供电",0);
        var scattered=new ContextStore.Hit(java.util.UUID.randomUUID(),"KNOWLEDGE","doc","manual",0,"深圳 供电",0);
        var hits=ContextStore.rank(java.util.List.of(scattered,exact),"深圳供电");
        assertEquals(exact.id(),hits.getFirst().id());
        assertTrue(hits.getFirst().exactPhrase());
        assertEquals(3,hits.getFirst().matchedTerms());
        assertEquals(3,hits.getFirst().queryTerms());
        assertFalse(ContextStore.exactPhrase("java","javascript"));
    }
    @Test void singleHanCharacterMatchesInsideLongerWords(){
        var hit=new ContextStore.Hit(java.util.UUID.randomUUID(),"KNOWLEDGE","doc","manual",0,"深圳供电",0);
        var ranked=ContextStore.rank(java.util.List.of(hit),"电");
        assertEquals(1,ranked.size());
        assertEquals(1,ranked.getFirst().matchedTerms());
    }
    @Test void multipleSingleHanTermsPreserveCoverage(){
        var hit=new ContextStore.Hit(java.util.UUID.randomUUID(),"KNOWLEDGE","电力","manual",0,"深圳供电供水",0);
        var ranked=ContextStore.rank(java.util.List.of(hit),"电 水");
        assertEquals(1,ranked.size());
        assertEquals(2,ranked.getFirst().matchedTerms());
        assertEquals(2,ranked.getFirst().queryTerms());
    }
    @Test void phraseMatchingPreservesWhitespaceNormalization(){
        assertTrue(ContextStore.exactPhrase("java  test","JAVA\ntest"));
        assertFalse(ContextStore.exactPhrase("java","javascript"));
    }
}
