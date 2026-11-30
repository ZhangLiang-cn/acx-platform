package cn.acx.context;

import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import cn.acx.evaluation.EvaluationService;

@Service
public class RetrievalEvaluationService {
    private final ContextStore context;
    private final HybridRetrievalService hybrid;
    public RetrievalEvaluationService(ContextStore context,HybridRetrievalService hybrid){this.context=context;this.hybrid=hybrid;}
    public record Label(UUID id,int chunk){}
    public record Request(String query,boolean knowledge,boolean memory,List<Label> relevant,boolean compareHybrid,boolean embeddingConsent){}
    public record Row(String strategy,RetrievalMetrics.Score metrics,List<Label> returned,long elapsedMs,int embeddingCalls){}
    public record Result(List<Row> rows,int k,String relevanceMethod,int embeddingCalls){}
    public Result evaluate(Request r){
        var relevant=validateRequest(r);
        var rows=new ArrayList<Row>();
        long started=System.nanoTime();
        var local=context.search(r.query(),r.knowledge(),r.memory());
        rows.add(row("LOCAL",local,relevant,(System.nanoTime()-started)/1_000_000,0));
        if(r.compareHybrid()){
            var basic=hybrid.search(r.query(),r.knowledge(),r.memory(),true);
            rows.add(row("HYBRID",basic.hits().stream().map(HybridRetrievalService.Match::hit).toList(),relevant,basic.elapsedMs(),1));
            var enhanced=hybrid.search(r.query(),r.knowledge(),r.memory(),true,true);
            rows.add(row("HYBRID_RERANK",enhanced.hits().stream().map(HybridRetrievalService.Match::hit).toList(),relevant,enhanced.elapsedMs(),1));
        }
        return new Result(List.copyOf(rows),5,"USER_BINARY_LABELS",r.compareHybrid()?2:0);
    }
    private Set<String> validateRequest(Request r){
        EvaluationService.validate(r.query(),16000,"检索问题");
        if(!r.knowledge()&&!r.memory())throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"请选择评测资料范围");
        if(r.relevant()==null||r.relevant().isEmpty()||r.relevant().size()>100)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"请标注 1 至 100 个相关片段");
        if(r.compareHybrid()&&!r.embeddingConsent())throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"对照实验需要单独确认向量查询授权");
        var relevant=new LinkedHashSet<String>();
        for(var label:r.relevant()){
            if(label==null||label.id()==null||label.chunk()<0||!relevant.add(key(label)))
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"相关片段标注无效或重复");
        }
        var available=new HashSet<String>();
        for(var hit:context.candidates(r.knowledge(),r.memory()))available.add(key(new Label(hit.id(),hit.chunk())));
        if(!available.containsAll(relevant))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"部分相关片段不在当前评测资料范围");
        return relevant;
    }
    public record BatchRequest(List<Request> cases){}
    public record Aggregate(String strategy,int cases,double precision,double recall,double mrr,double ndcg,double meanElapsedMs,int embeddingCalls){}
    public record BatchResult(List<Result> cases,List<Aggregate> aggregates,int embeddingCalls){}
    public BatchResult evaluateBatch(BatchRequest batch){
        if(batch==null||batch.cases()==null||batch.cases().isEmpty()||batch.cases().size()>10)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"批量评测须包含 1 至 10 个案例");
        // Validate the complete batch before any provider invocation.
        for(var request:batch.cases()){
            if(request==null)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"评测案例不能为空");
            validateRequest(request);
        }
        // Compare strategies on identical case populations, never a mixed cohort.
        boolean compare=batch.cases().getFirst().compareHybrid();
        if(batch.cases().stream().anyMatch(request->request.compareHybrid()!=compare))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"同一批次必须使用一致的对照策略，避免不同样本造成指标偏差");
        var results=new ArrayList<Result>();
        for(var request:batch.cases())results.add(evaluate(request));
        var grouped=new LinkedHashMap<String,List<Row>>();
        for(var result:results)for(var row:result.rows())grouped.computeIfAbsent(row.strategy(),k->new ArrayList<>()).add(row);
        var aggregates=new ArrayList<Aggregate>();
        grouped.forEach((strategy,rows)->aggregates.add(new Aggregate(strategy,rows.size(),
            rows.stream().mapToDouble(x->x.metrics().precision()).average().orElse(0),
            rows.stream().mapToDouble(x->x.metrics().recall()).average().orElse(0),
            rows.stream().mapToDouble(x->x.metrics().mrr()).average().orElse(0),
            rows.stream().mapToDouble(x->x.metrics().ndcg()).average().orElse(0),
            rows.stream().mapToLong(Row::elapsedMs).average().orElse(0),
            rows.stream().mapToInt(Row::embeddingCalls).sum())));
        return new BatchResult(List.copyOf(results),List.copyOf(aggregates),results.stream().mapToInt(Result::embeddingCalls).sum());
    }
    private static Row row(String strategy,List<ContextStore.Hit> hits,Set<String> relevant,long elapsed,int calls){
        var labels=hits.stream().map(h->new Label(h.id(),h.chunk())).toList();
        return new Row(strategy,RetrievalMetrics.evaluate(labels.stream().map(RetrievalEvaluationService::key).toList(),relevant,5),labels,elapsed,calls);
    }
    private static String key(Label label){return label.id()+":"+label.chunk();}
}
