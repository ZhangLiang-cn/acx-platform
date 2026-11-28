package cn.acx.context;
import java.util.*;

/** Cosine ranking for already generated embeddings, without model inference. */
final class VectorRanking {
    private VectorRanking(){}
    static final int MAX_DIMENSIONS=4096,MAX_CANDIDATES=10000;
    record Candidate(RankFusion.Key key,double[] vector){}
    record Match(RankFusion.Key key,double cosine){}
    static double[] normalize(double[] values){
        Objects.requireNonNull(values);
        if(values.length<1||values.length>MAX_DIMENSIONS)throw new IllegalArgumentException("Invalid embedding dimensions");
        double scale=0;
        for(double v:values){
            if(!Double.isFinite(v))throw new IllegalArgumentException("Non-finite embedding");
            scale=Math.max(scale,Math.abs(v));
        }
        if(scale==0)throw new IllegalArgumentException("Zero embedding");
        double sum=0;
        for(double v:values){double scaled=v/scale;sum+=scaled*scaled;}
        double norm=Math.sqrt(sum);
        var out=new double[values.length];
        for(int i=0;i<out.length;i++)out[i]=(values[i]/scale)/norm;
        return out;
    }
    static List<Match> rank(double[] query,List<Candidate> candidates,int limit,double minimum){
        if(limit<1||limit>MAX_CANDIDATES||candidates.size()>MAX_CANDIDATES||!Double.isFinite(minimum)||minimum< -1||minimum>1)
            throw new IllegalArgumentException("Invalid ranking bounds");
        var q=normalize(query);
        var seen=new HashSet<RankFusion.Key>();
        var bestFirst=Comparator.comparingDouble(Match::cosine).reversed()
            .thenComparing(m->m.key().id()).thenComparingInt(m->m.key().chunk());
        var result=new PriorityQueue<Match>(Math.min(limit,64),bestFirst.reversed());
        for(var c:candidates){
            Objects.requireNonNull(c);Objects.requireNonNull(c.key());Objects.requireNonNull(c.key().id());
            if(c.key().chunk()<0||!seen.add(c.key())||c.vector().length!=q.length)throw new IllegalArgumentException("Invalid or duplicate embedding");
            var v=normalize(c.vector());
            double score=0;
            for(int i=0;i<q.length;i++)score+=q[i]*v[i];
            score=Math.max(-1,Math.min(1,score));
            if(score>=minimum){
                var match=new Match(c.key(),score);
                if(result.size()<limit)result.add(match);
                else if(bestFirst.compare(match,result.peek())<0){result.poll();result.add(match);}
            }
        }
        return result.stream().sorted(bestFirst).toList();
    }
}
