package cn.acx.context;
import java.util.*;

/** Optional deterministic evidence reranking. Not a learned cross-encoder. */
final class EvidenceReranker {
    private EvidenceReranker(){}
    record Candidate(RankFusion.Key key,double fusionScore,int matchedTerms,int queryTerms,boolean exactPhrase,Integer lexicalRank,Integer semanticRank){}
    record Ranked(Candidate candidate,double score,int originalRank){}
    static List<Ranked> rank(List<Candidate> candidates){
        if(candidates.size()>100)throw new IllegalArgumentException("Too many reranking candidates");
        if(candidates.isEmpty())return List.of();
        var seen=new HashSet<RankFusion.Key>();
        double max=0;
        for(var c:candidates){
            if(c==null||c.key()==null||c.key().id()==null||c.key().chunk()<0||!seen.add(c.key())||
                !Double.isFinite(c.fusionScore())||c.fusionScore()<=0||c.matchedTerms()<0||
                c.queryTerms()<c.matchedTerms()||!validRank(c.lexicalRank())||!validRank(c.semanticRank())||
                (c.lexicalRank()==null&&c.semanticRank()==null))throw new IllegalArgumentException("Invalid reranking candidate");
            max=Math.max(max,c.fusionScore());
        }
        var ranked=new ArrayList<Ranked>();
        for(int i=0;i<candidates.size();i++){
            var c=candidates.get(i);
            double coverage=c.queryTerms()==0?0:(double)c.matchedTerms()/c.queryTerms();
            // Preserve the dominant RRF signal; small bounded lexical evidence boosts.
            double score=0.85*(c.fusionScore()/max)+0.10*coverage+(c.exactPhrase()?0.05:0);
            ranked.add(new Ranked(c,score,i+1));
        }
        ranked.sort(Comparator.comparingDouble(Ranked::score).reversed().thenComparingInt(Ranked::originalRank));
        return List.copyOf(ranked);
    }
    private static boolean validRank(Integer rank){return rank==null||(rank>=1&&rank<=50);}
}
