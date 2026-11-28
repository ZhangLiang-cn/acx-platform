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
    private static Row row(String strategy,List<ContextStore.Hit> hits,Set<String> relevant,long elapsed,int calls){
        var labels=hits.stream().map(h->new Label(h.id(),h.chunk())).toList();
        return new Row(strategy,RetrievalMetrics.evaluate(labels.stream().map(RetrievalEvaluationService::key).toList(),relevant,5),labels,elapsed,calls);
    }
    private static String key(Label label){return label.id()+":"+label.chunk();}
}
