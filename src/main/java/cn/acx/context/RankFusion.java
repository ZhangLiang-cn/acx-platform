package cn.acx.context;

import java.util.*;

/** Reciprocal rank fusion over independently ranked document chunks.
 * Scores are relative ranking signals, not confidence probabilities.
 */
final class RankFusion {
    private RankFusion(){}
    static final int K=60;
    record Key(UUID id,int chunk){}
    record Ranked(Key key,double score,int matchedLists){}
    static List<Ranked> fuse(List<List<Key>> lists,int limit){
        Objects.requireNonNull(lists);
        if(limit<1||limit>10000||lists.size()>8)throw new IllegalArgumentException("Invalid rank fusion bounds");
        var scores=new HashMap<Key,Double>();
        var matched=new HashMap<Key,Integer>();
        for(var list:lists){
            Objects.requireNonNull(list);
            if(list.size()>10000)throw new IllegalArgumentException("Ranking too large");
            var seen=new HashSet<Key>();
            int rank=0;
            for(var key:list){
                Objects.requireNonNull(key);
                Objects.requireNonNull(key.id());
                if(key.chunk()<0)throw new IllegalArgumentException("Invalid chunk");
                if(!seen.add(key))continue;
                rank++;
                scores.merge(key,1.0/(K+rank),Double::sum);
                matched.merge(key,1,Integer::sum);
            }
        }
        var bestFirst=Comparator.comparingDouble(Ranked::score).reversed()
            .thenComparing(Comparator.comparingInt(Ranked::matchedLists).reversed())
            .thenComparing(e->e.key().id()).thenComparingInt(e->e.key().chunk());
        var top=new PriorityQueue<Ranked>(Math.min(limit,64),bestFirst.reversed());
        for(var e:scores.entrySet()){
            var ranked=new Ranked(e.getKey(),e.getValue(),matched.get(e.getKey()));
            if(top.size()<limit)top.add(ranked);
            else if(bestFirst.compare(ranked,top.peek())<0){top.poll();top.add(ranked);}
        }
        return top.stream().sorted(bestFirst).toList();
    }
}
