package cn.acx.context;

import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RetrievalMetricsTest {
    @Test void perfectRanking(){
        var s=RetrievalMetrics.evaluate(List.of("a","b","c"),Set.of("a","b","c"),3);
        assertEquals(1.0,s.precision(),1e-12);
        assertEquals(1.0,s.recall(),1e-12);
        assertEquals(1.0,s.mrr(),1e-12);
        assertEquals(1.0,s.ndcg(),1e-12);
    }
    @Test void incompleteRankingUsesFixedKDenominator(){
        var s=RetrievalMetrics.evaluate(List.of("x","a"),Set.of("a","b"),5);
        assertEquals(2,s.returned());
        assertEquals(1,s.relevantRetrieved());
        assertEquals(0.2,s.precision(),1e-12);
        assertEquals(0.5,s.recall(),1e-12);
        assertEquals(0.5,s.mrr(),1e-12);
        double discount=Math.log(2)/Math.log(3);
        assertEquals(discount/(1+discount),s.ndcg(),1e-12);
    }
    @Test void cutoffAndEmptyResults(){
        var s=RetrievalMetrics.evaluate(List.of("x","a"),Set.of("a"),1);
        assertEquals(0,s.relevantRetrieved());
        assertEquals(0.0,s.ndcg(),1e-12);
        var empty=RetrievalMetrics.evaluate(List.of(),Set.of("a"),5);
        assertEquals(0.0,empty.precision(),1e-12);
        assertEquals(0.0,empty.recall(),1e-12);
        assertEquals(0.0,empty.mrr(),1e-12);
        assertEquals(0.0,empty.ndcg(),1e-12);
    }
    @Test void rejectsInvalidLabelsAndDuplicateResults(){
        assertThrows(IllegalArgumentException.class,()->RetrievalMetrics.evaluate(List.of("a","a"),Set.of("a"),5));
        assertThrows(IllegalArgumentException.class,()->RetrievalMetrics.evaluate(List.of("a"),Set.of(),5));
        assertThrows(IllegalArgumentException.class,()->RetrievalMetrics.evaluate(List.of(" "),Set.of("a"),5));
        assertThrows(IllegalArgumentException.class,()->RetrievalMetrics.evaluate(List.of("a"),Set.of("a"),0));
        assertThrows(IllegalArgumentException.class,()->RetrievalMetrics.evaluate(List.of("a"),Set.of("a"),101));
    }
}
