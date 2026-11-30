package cn.acx.context;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class HybridRetrievalServiceTest {
    private static ContextStore.Hit hit(int id,String text){
        return new ContextStore.Hit(new UUID(0,id),"KNOWLEDGE","document","fixture",0,text,0);
    }
    @Test void combinesLexicalAndSemanticCandidatesWithTransparentRanks(){
        var context=mock(ContextStore.class);
        var vectors=mock(VectorStore.class);
        var gateway=mock(EmbeddingGateway.class);
        var shared=hit(1,"java");
        var lexicalOnly=hit(2,"java database");
        var semanticOnly=hit(3,"software development");
        when(gateway.status()).thenReturn(new EmbeddingGateway.Status(true,"fixture",2,"HTTPS",0));
        when(gateway.fingerprint()).thenReturn("fingerprint");
        when(context.candidates(true,false)).thenReturn(List.of(shared,lexicalOnly,semanticOnly));
        when(vectors.current("fingerprint",2,true,false)).thenReturn(List.of(
            new VectorStore.Indexed(shared,new double[]{1,0}),
            new VectorStore.Indexed(semanticOnly,new double[]{0.8,0.2})));
        when(gateway.embed("java")).thenReturn(new double[]{1,0});
        var result=new HybridRetrievalService(context,vectors,gateway).search("java",true,false,true);
        assertEquals(shared.id(),result.hits().getFirst().hit().id());
        assertEquals(2,result.lexicalCandidates());
        assertEquals(2,result.semanticCandidates());
        assertEquals(2,result.indexedCandidates());
        assertNotNull(result.hits().getFirst().lexicalRank());
        assertEquals(1,result.hits().getFirst().semanticRank());
        assertEquals(1.0,result.hits().getFirst().cosine(),1e-9);
        assertTrue(result.hits().stream().anyMatch(m->m.hit().id().equals(semanticOnly.id())&&m.lexicalRank()==null&&m.semanticRank()!=null));
        assertTrue(result.hits().stream().anyMatch(m->m.hit().id().equals(lexicalOnly.id())&&m.semanticRank()==null&&m.cosine()==null));
        verify(gateway,times(1)).embed("java");
    }
    @Test void rejectsUnconfirmedQueriesBeforeAnyLookupOrProviderCall(){
        var context=mock(ContextStore.class);
        var vectors=mock(VectorStore.class);
        var gateway=mock(EmbeddingGateway.class);
        var service=new HybridRetrievalService(context,vectors,gateway);
        assertThrows(org.springframework.web.server.ResponseStatusException.class,()->service.search("java",true,false,false));
        verifyNoInteractions(context,vectors,gateway);
    }
    @Test void emptyIndexDoesNotSendQuery(){
        var context=mock(ContextStore.class);
        var vectors=mock(VectorStore.class);
        var gateway=mock(EmbeddingGateway.class);
        when(gateway.status()).thenReturn(new EmbeddingGateway.Status(true,"fixture",2,"HTTPS",0));
        when(gateway.fingerprint()).thenReturn("fingerprint");
        when(vectors.current("fingerprint",2,false,true)).thenReturn(List.of());
        var service=new HybridRetrievalService(context,vectors,gateway);
        assertThrows(org.springframework.web.server.ResponseStatusException.class,()->service.search("java",false,true,true));
        verify(gateway,never()).embed(anyString());
        verifyNoInteractions(context);
    }
}
