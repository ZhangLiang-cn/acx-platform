package cn.acx.context;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class EvidenceRerankerTest {
    private static EvidenceReranker.Candidate c(int id,double fusion,int matched,int terms,boolean phrase){
        return new EvidenceReranker.Candidate(new RankFusion.Key(new UUID(0,id),0),fusion,matched,terms,phrase,1,null);
    }
    @Test void boundedCoverageCanBreakCloseFusionScores(){
        var a=c(1,0.020,0,2,false);var b=c(2,0.019,2,2,true);
        var ranked=EvidenceReranker.rank(List.of(a,b));
        assertEquals(b,ranked.getFirst().candidate());
        assertEquals(2,ranked.getFirst().originalRank());
        assertTrue(ranked.stream().allMatch(r->r.score()>=0&&r.score()<=1));
    }
    @Test void strongFusionSignalDominatesWeakLexicalBoost(){
        var a=c(1,0.032,0,2,false);var b=c(2,0.016,2,2,true);
        assertEquals(a,EvidenceReranker.rank(List.of(a,b)).getFirst().candidate());
    }
    @Test void preservesTiesAndRejectsInvalidInput(){
        var a=c(1,0.02,0,0,false);var b=c(2,0.02,0,0,false);
        assertEquals(b,EvidenceReranker.rank(List.of(b,a)).getFirst().candidate());
        assertThrows(IllegalArgumentException.class,()->EvidenceReranker.rank(List.of(a,a)));
        assertThrows(IllegalArgumentException.class,()->EvidenceReranker.rank(List.of(c(3,Double.NaN,0,0,false))));
        assertTrue(EvidenceReranker.rank(List.of()).isEmpty());
    }
    @Test void normalizationPreservesExtremeFiniteScores(){
        for(double magnitude:new double[]{Double.MIN_VALUE,Double.MAX_VALUE}){
            var ranked=EvidenceReranker.rank(List.of(c(1,magnitude,0,1,false)));
            assertEquals(0.85,ranked.getFirst().score(),1e-12);
        }
    }
}
