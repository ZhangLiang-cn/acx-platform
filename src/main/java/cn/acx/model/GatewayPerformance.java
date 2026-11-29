package cn.acx.model;

import java.time.Instant;
import java.util.*;
import com.fasterxml.jackson.annotation.JsonInclude;

/** Fixed-size recent completion samples, independent of request contents. */
public final class GatewayPerformance {
    static final int CAPACITY=128;
    private record Sample(boolean succeeded,long millis){}
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record Group(String location,String mode,int count,int succeeded,int failed,Long p50Ms,Long p95Ms){}
    public record Snapshot(int capacityPerGroup,String asOf,List<Group> groups){}
    private final List<ArrayDeque<Sample>> groups=List.of(new ArrayDeque<>(),new ArrayDeque<>(),new ArrayDeque<>(),new ArrayDeque<>());
    synchronized void record(boolean local,boolean stream,boolean success,long nanos){
        if(nanos<0)return;
        var queue=groups.get((local?0:2)+(stream?1:0));
        if(queue.size()==CAPACITY)queue.removeFirst();
        queue.addLast(new Sample(success,nanos/1_000_000));
    }
    public Snapshot snapshot(){
        List<List<Sample>> copies;
        String asOf;
        synchronized(this){copies=groups.stream().map(List::copyOf).toList();asOf=Instant.now().toString();}
        var result=new ArrayList<Group>(4);
        for(int i=0;i<4;i++){
            var rows=copies.get(i);
            long[] latency=rows.stream().filter(Sample::succeeded).mapToLong(Sample::millis).sorted().toArray();
            result.add(new Group(i<2?"LOCAL":"CLOUD",i%2==0?"SYNC":"STREAM",rows.size(),latency.length,rows.size()-latency.length,percentile(latency,50),percentile(latency,95)));
        }
        return new Snapshot(CAPACITY,asOf,List.copyOf(result));
    }
    static Long percentile(long[] sorted,int percent){
        if(sorted.length==0)return null;
        return sorted[(sorted.length*percent+99)/100-1];
    }
}
