package cn.acx.context;

import java.util.*;

/** Binary relevance metrics for an explicitly labelled retrieval fixture. */
public final class RetrievalMetrics {
    private RetrievalMetrics(){}
    public record Score(int k,int returned,int relevantTotal,int relevantRetrieved,double precision,double recall,double mrr,double ndcg){}
    public static Score evaluate(List<String> ranked,Set<String> relevant,int k){
        Objects.requireNonNull(ranked);Objects.requireNonNull(relevant);
        if(k<1||k>100||ranked.size()>10000||relevant.size()>10000||relevant.isEmpty())throw new IllegalArgumentException("Invalid evaluation scope");
        if(ranked.stream().anyMatch(s->s==null||s.isBlank())||relevant.stream().anyMatch(s->s==null||s.isBlank())||new HashSet<>(ranked).size()!=ranked.size())throw new IllegalArgumentException("Invalid or duplicate evidence identifiers");
        int found=0,returned=Math.min(k,ranked.size());
        double reciprocal=0,dcg=0,idcg=0;
        for(int i=0;i<returned;i++){
            if(relevant.contains(ranked.get(i))){
                found++;
                if(reciprocal==0)reciprocal=1.0/(i+1);
                dcg+=discount(i);
            }
        }
        for(int i=0;i<Math.min(k,relevant.size());i++)idcg+=discount(i);
        return new Score(k,returned,relevant.size(),found,(double)found/k,(double)found/relevant.size(),reciprocal,dcg/idcg);
    }
    private static double discount(int index){return Math.log(2)/Math.log(index+2);}
}
