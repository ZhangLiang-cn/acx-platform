package cn.acx.api;

import cn.acx.context.ContextStore;
import cn.acx.context.HybridRetrievalService;
import java.util.Map;
import java.util.UUID;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/context")
public class ContextController {
    private final ContextStore store;
    private final HybridRetrievalService hybrid;
    public ContextController(ContextStore store,HybridRetrievalService hybrid){this.store=store;this.hybrid=hybrid;}
    public record HybridSearch(String query,boolean knowledge,boolean memory,boolean consent,boolean rerank){}
    @PostMapping("/search/hybrid") public Object hybrid(@RequestBody HybridSearch input){return hybrid.search(input.query(),input.knowledge(),input.memory(),input.consent(),input.rerank());}
    public record StrategyPreview(String query,boolean knowledge,boolean memory,boolean consent){}
    @PostMapping("/search/strategy-preview") public Object strategyPreview(@RequestBody StrategyPreview input){
        return hybrid.decide(input.query(),input.knowledge(),input.memory(),input.consent());
    }
    @GetMapping public Object list(@RequestParam String kind){return store.list(kind);}
    @GetMapping("/{id}") public Object detail(@PathVariable UUID id){return store.get(id);}
    @PostMapping public Object create(@RequestBody ContextStore.Create input){return store.create(input);}
    @PostMapping("/{id}/update") public Object update(@PathVariable UUID id,@RequestBody ContextStore.Update input){return store.update(id,input);}
    @GetMapping("/{id}/revisions") public Object history(@PathVariable UUID id){return store.history(id);}
    @GetMapping("/{id}/revisions/{revision}") public Object revision(@PathVariable UUID id,@PathVariable int revision){return store.revision(id,revision);}
    @PostMapping("/{id}/restore") public Object restore(@PathVariable UUID id,@RequestBody ContextStore.Restore request){return store.restore(id,request);}
    @PostMapping("/{id}/delete") public Object delete(@PathVariable UUID id){store.delete(id);return Map.of("deleted",true);}
    public record Search(String query,boolean knowledge,boolean memory){}
    @PostMapping("/search/diagnostics") public Object diagnostics(@RequestBody Search input){
        long started=System.nanoTime();
        var result=store.searchDetailed(input.query(),input.knowledge(),input.memory());
        return Map.of("hits",result.hits(),"rankedCandidates",result.rankedCandidates(),
            "duplicatesSkipped",result.duplicatesSkipped(),"documentLimitSkipped",result.documentLimitSkipped(),
            "unvisitedCandidates",Math.max(0,result.rankedCandidates()-result.hits().size()-result.duplicatesSkipped()-result.documentLimitSkipped()),
            "elapsedMs",(System.nanoTime()-started)/1_000_000,"method","BM25_COVERAGE_PHRASE");
    }
    @PostMapping("/search") public Object search(@RequestBody Search input){return store.search(input.query(),input.knowledge(),input.memory());}
}
