package cn.acx.context;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RankFusionTest {
    private static RankFusion.Key key(int id){return new RankFusion.Key(new UUID(0,id),0);}
    @Test void sharedCandidatesRiseAboveSingleListCandidates(){
        var a=key(1);var b=key(2);var c=key(3);
        var ranked=RankFusion.fuse(List.of(List.of(a,b),List.of(c,b)),3);
        assertEquals(b,ranked.getFirst().key());
        assertEquals(2,ranked.getFirst().matchedLists());
        assertEquals(2.0/62,ranked.getFirst().score(),1e-12);
    }
    @Test void deduplicatesWithinEachRanking(){
        var a=key(1);var b=key(2);
        var ranked=RankFusion.fuse(List.of(List.of(a,a,b)),2);
        assertEquals(1.0/61,ranked.getFirst().score(),1e-12);
        assertEquals(1.0/62,ranked.getLast().score(),1e-12);
    }
    @Test void stableTiesAndLimits(){
        var a=key(1);var b=key(2);
        assertEquals(a,RankFusion.fuse(List.of(List.of(b),List.of(a)),1).getFirst().key());
        assertTrue(RankFusion.fuse(List.of(),5).isEmpty());
        assertThrows(IllegalArgumentException.class,()->RankFusion.fuse(List.of(),0));
    }
    @Test void differentChunksRemainDistinct(){
        var a=key(1);var b=new RankFusion.Key(a.id(),1);
        assertEquals(2,RankFusion.fuse(List.of(List.of(a,b)),5).size());
    }
    @Test void boundedFusionPreservesFullRankingOrder(){
        var random=new Random(42);
        var first=new ArrayList<RankFusion.Key>();
        var second=new ArrayList<RankFusion.Key>();
        for(int i=1;i<=300;i++){first.add(key(i));if(i%2==0)second.add(key(i));}
        Collections.shuffle(first,random);
        Collections.shuffle(second,random);
        var lists=List.<List<RankFusion.Key>>of(first,second);
        var full=RankFusion.fuse(lists,300);
        for(int k:new int[]{1,5,20,64,299,300})
            assertEquals(full.subList(0,k),RankFusion.fuse(lists,k));
    }
}
