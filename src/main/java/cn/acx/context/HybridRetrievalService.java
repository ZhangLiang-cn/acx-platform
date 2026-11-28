package cn.acx.context;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import cn.acx.evaluation.EvaluationService;

@Service
public class HybridRetrievalService {
    private final ContextStore context;
    private final VectorStore vectors;
    private final EmbeddingGateway gateway;
    public HybridRetrievalService(ContextStore context,VectorStore vectors,EmbeddingGateway gateway){
        this.context=context;this.vectors=vectors;this.gateway=gateway;
    }
    public record Match(ContextStore.Hit hit,Integer lexicalRank,Integer semanticRank,Double cosine,double fusionScore,Integer originalRank,Double rerankScore){public Match(ContextStore.Hit hit,Integer lexicalRank,Integer semanticRank,Double cosine,double fusionScore){this(hit,lexicalRank,semanticRank,cosine,fusionScore,null,null);}}
    public record Result(List<Match> hits,int lexicalCandidates,int semanticCandidates,int indexedCandidates,long elapsedMs,String method){}
    public Result search(String query,boolean knowledge,boolean memory,boolean consent){return search(query,knowledge,memory,consent,false);}
    public Result search(String query,boolean knowledge,boolean memory,boolean consent,boolean rerank){
        EvaluationService.validate(query,16000,"检索问题");
        if(!knowledge&&!memory)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"请选择检索范围");
        if(!consent)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"混合检索需要确认发送查询文本至向量服务");
        var config=gateway.status();
        if(!config.configured())throw new ResponseStatusException(HttpStatus.CONFLICT,"尚未配置向量模型");
        long started=System.nanoTime();
        var indexed=vectors.current(gateway.fingerprint(),config.dimensions(),knowledge,memory);
        if(indexed.isEmpty())throw new ResponseStatusException(HttpStatus.CONFLICT,"所选范围暂无有效向量索引，请先构建索引");
        var lexical=ContextStore.rank(context.candidates(knowledge,memory),query);
        var queryVector=gateway.embed(query);
        var semantic=VectorRanking.rank(queryVector,indexed.stream().map(i->new VectorRanking.Candidate(key(i.hit()),i.vector())).toList(),50,0.0);
        var hits=new HashMap<RankFusion.Key,ContextStore.Hit>();
        for(var i:indexed)hits.put(key(i.hit()),i.hit());
        for(var h:lexical)hits.put(key(h),h);
        var lexRanks=new HashMap<RankFusion.Key,Integer>();
        var semRanks=new HashMap<RankFusion.Key,Integer>();
        var cosines=new HashMap<RankFusion.Key,Double>();
        var lex=lexical.stream().limit(50).map(HybridRetrievalService::key).toList();
        var sem=semantic.stream().map(VectorRanking.Match::key).toList();
        for(int i=0;i<lex.size();i++)lexRanks.put(lex.get(i),i+1);
        for(int i=0;i<sem.size();i++){semRanks.put(sem.get(i),i+1);cosines.put(sem.get(i),semantic.get(i).cosine());}
        var fused=RankFusion.fuse(List.of(lex,sem),100);
        var ranked=new ArrayList<ContextStore.Hit>();
        var metadata=new HashMap<RankFusion.Key,Match>();
        for(var rank:fused){
            var h=hits.get(rank.key());
            var scored=new ContextStore.Hit(h.id(),h.kind(),h.title(),h.source(),h.chunk(),h.text(),rank.score(),h.matchedTerms(),h.queryTerms(),h.exactPhrase());
            ranked.add(scored);
            metadata.put(rank.key(),new Match(scored,lexRanks.get(rank.key()),semRanks.get(rank.key()),cosines.get(rank.key()),rank.score()));
        }
        if(rerank){
            var candidates=ranked.stream().map(h->{
                var m=metadata.get(key(h));
                return new EvidenceReranker.Candidate(key(h),m.fusionScore(),h.matchedTerms(),h.queryTerms(),h.exactPhrase(),m.lexicalRank(),m.semanticRank());
            }).toList();
            var reordered=EvidenceReranker.rank(candidates);
            ranked.clear();
            for(var row:reordered){
                var k=row.candidate().key();
                var m=metadata.get(k);
                ranked.add(m.hit());
                metadata.put(k,new Match(m.hit(),m.lexicalRank(),m.semanticRank(),m.cosine(),m.fusionScore(),row.originalRank(),row.score()));
            }
        }
        return new Result(ContextStore.diversify(ranked).stream().map(h->metadata.get(key(h))).toList(),lexical.size(),semantic.size(),indexed.size(),(System.nanoTime()-started)/1_000_000,rerank?"BM25_EMBEDDING_RRF_RERANK":"BM25_EMBEDDING_RRF");
    }
    public AdaptiveRetrieval.Decision decide(String query,boolean knowledge,boolean memory,boolean consent){
        EvaluationService.validate(query,16000,"检索问题");
        if(!knowledge&&!memory)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"请选择检索范围");
        var config=gateway.status();
        if(!config.configured()||!consent)return AdaptiveRetrieval.select(query,config.configured(),true,consent);
        boolean available=vectors.hasCurrent(gateway.fingerprint(),config.dimensions(),knowledge,memory);
        return AdaptiveRetrieval.select(query,true,available,true);
    }
    private static RankFusion.Key key(ContextStore.Hit hit){return new RankFusion.Key(hit.id(),hit.chunk());}
}
