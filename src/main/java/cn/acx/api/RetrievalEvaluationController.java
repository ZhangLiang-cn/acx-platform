package cn.acx.api;

import cn.acx.context.RetrievalEvaluationService;
import cn.acx.context.RetrievalEvaluationStore;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/retrieval-evaluations")
public class RetrievalEvaluationController {
    private final RetrievalEvaluationService evaluations;
    private final RetrievalEvaluationStore store;
    public RetrievalEvaluationController(RetrievalEvaluationService evaluations,RetrievalEvaluationStore store){this.evaluations=evaluations;this.store=store;}
    @PostMapping("/run")
    public RetrievalEvaluationService.Result run(@RequestBody RetrievalEvaluationService.Request input){
        return evaluations.evaluate(input);
    }
    @PostMapping("/batch")
    public RetrievalEvaluationService.BatchResult batch(@RequestBody RetrievalEvaluationService.BatchRequest input){
        return evaluations.evaluateBatch(input);
    }
    public record SavedRun(UUID id,RetrievalEvaluationService.Result result){}
    @PostMapping("/run-and-save")
    public SavedRun runAndSave(@RequestBody RetrievalEvaluationService.Request input){
        var result=evaluations.evaluate(input);
        return new SavedRun(store.save(input,result),result);
    }
    @GetMapping
    public List<Map<String,Object>> history(@RequestParam(defaultValue="20") int limit,@RequestParam(defaultValue="0") int offset){
        if(limit<1||limit>50||offset<0||offset>100000)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"历史分页参数无效");
        return store.list(limit,offset);
    }
    @GetMapping("/{id}")
    public Map<String,Object> detail(@PathVariable UUID id){
        return store.detail(id).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"实验记录不存在"));
    }
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id){
        if(!store.delete(id))throw new ResponseStatusException(HttpStatus.NOT_FOUND,"实验记录不存在");
    }
}
