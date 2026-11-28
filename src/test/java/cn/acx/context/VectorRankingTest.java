package cn.acx.context;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class VectorRankingTest {
    private static VectorRanking.Candidate candidate(int id,double... vector){return new VectorRanking.Candidate(new RankFusion.Key(new UUID(0,id),0),vector);}
    @Test void ranksCosineAndFiltersNegativeScores(){
        var a=candidate(1,2,0);var b=candidate(2,1,1);var c=candidate(3,-1,0);
        var result=VectorRanking.rank(new double[]{1,0},List.of(c,b,a),5,0);
        assertEquals(List.of(a.key(),b.key()),result.stream().map(VectorRanking.Match::key).toList());
        assertEquals(1,result.getFirst().cosine(),1e-12);
        assertEquals(Math.sqrt(0.5),result.getLast().cosine(),1e-12);
    }
    @Test void handlesExtremeMagnitudes(){
        for(double magnitude:new double[]{Double.MAX_VALUE,Double.MIN_VALUE}){
            var normalized=VectorRanking.normalize(new double[]{magnitude,magnitude});
            assertEquals(Math.sqrt(0.5),normalized[0],1e-12);
        }
    }
    @Test void rejectsInvalidEmbeddings(){
        assertThrows(IllegalArgumentException.class,()->VectorRanking.normalize(new double[]{0,0}));
        assertThrows(IllegalArgumentException.class,()->VectorRanking.normalize(new double[]{Double.NaN}));
        assertThrows(IllegalArgumentException.class,()->VectorRanking.rank(new double[]{1,0},List.of(candidate(1,1)),5,0));
        var a=candidate(1,1,0);
        assertThrows(IllegalArgumentException.class,()->VectorRanking.rank(new double[]{1,0},List.of(a,a),5,0));
    }
    @Test void stableTiesAndLimit(){
        var a=candidate(1,1,0);var b=candidate(2,1,0);
        assertEquals(a.key(),VectorRanking.rank(new double[]{1,0},List.of(b,a),1,0).getFirst().key());
    }
}
