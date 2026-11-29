package cn.acx.api;
import cn.acx.model.ModelGateway;
import cn.acx.model.ModelHealthService;
import cn.acx.evaluation.EvaluationService;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class AcxController {
    private final ModelGateway gateway;
    private final EvaluationService evaluations;
    private final ModelHealthService health;
    @org.springframework.beans.factory.annotation.Autowired(required=false) private cn.acx.evolution.CognitiveEvolutionService evolution;
    public AcxController(ModelGateway gateway,EvaluationService evaluations,ModelHealthService health) {this.gateway=gateway;this.evaluations=evaluations;this.health=health;}
    public record Chat(String modelId,String message,Integer maxOutputTokens,boolean reuseCache,List<cn.acx.cognitive.ConversationHistory.Turn> history) {
        public Chat(String modelId,String message,Integer maxOutputTokens,boolean reuseCache){this(modelId,message,maxOutputTokens,reuseCache,List.of());}
        public Chat(String modelId,String message,Integer maxOutputTokens){this(modelId,message,maxOutputTokens,false,List.of());}
        public Chat(String modelId,String message){this(modelId,message,null,false,List.of());}
    }
    @GetMapping("/api/v1/model-runtime/cache") public Object cache(){return gateway.cacheStatus();}
    @PostMapping("/api/v1/model-runtime/cache/clear") public Object clearCache(){gateway.clearCache();return gateway.cacheStatus();}
    @GetMapping("/api/v1/model-runtime/performance") public Object performance(){return gateway.performance();}
    @GetMapping("/api/v1/model-runtime/local") public Object localRuntime(){return gateway.localRuntime();}
    @GetMapping("/api/v1/model-runtime/counters") public Object counters(){return gateway.runtimeCounters();}
    @GetMapping("/api/v1/model-runtime") public Object runtime(){return gateway.runtimeLimits();}
    @GetMapping("/api/v1/models") public Object models(){return gateway.list();}
    @PostMapping("/api/v1/models/{id}/probe") public Object probe(@PathVariable String id){
        return health.probe(id);
    }
    @GetMapping("/api/v1/model-profiles") public Object profiles(){return health.profiles();}
    @PostMapping("/api/v1/chat") public Object chat(@RequestBody Chat request){
        EvaluationService.validate(request.message(),16000,"消息");
        var history=cn.acx.cognitive.ConversationHistory.validate(request.history());
        int limit=request.maxOutputTokens()==null?1024:request.maxOutputTokens();
        if(request.reuseCache()&&!history.isEmpty())throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"多轮对话不支持单轮缓存");
        if(request.reuseCache()){
            var result=gateway.generateDirectCached(request.modelId(),request.message(),limit);
            var answer=result.answer();
            Map<String,Object> data=new LinkedHashMap<>();
            data.put("content",answer.content());data.put("tokens",answer.tokens());data.put("promptTokens",answer.promptTokens());data.put("completionTokens",answer.completionTokens());data.put("finishReason",answer.finishReason());data.put("latencyMs",answer.latencyMs());data.put("cacheHit",result.cacheHit());data.put("coalesced",result.coalesced());data.put("calls",result.calls());
            if(evolution!=null)try{data.put("observationId",evolution.observeDirect(request.modelId(),answer,result.calls()).toString());}catch(org.springframework.dao.DataAccessException e){org.slf4j.LoggerFactory.getLogger(AcxController.class).warn("Cognitive observation unavailable: {}",e.getClass().getSimpleName());}
            return data;
        }
        var answer=gateway.generate(request.modelId(),cn.acx.cognitive.ConversationHistory.messages(history,request.message()),limit);
        if(evolution==null)return answer;
        Map<String,Object> data=new LinkedHashMap<>();data.put("content",answer.content());data.put("tokens",answer.tokens());data.put("promptTokens",answer.promptTokens());data.put("completionTokens",answer.completionTokens());data.put("finishReason",answer.finishReason());data.put("latencyMs",answer.latencyMs());data.put("calls",1);
        try{data.put("observationId",evolution.observeDirect(request.modelId(),answer,1).toString());}catch(org.springframework.dao.DataAccessException e){org.slf4j.LoggerFactory.getLogger(AcxController.class).warn("Cognitive observation unavailable: {}",e.getClass().getSimpleName());}
        return data;
    }
    @PostMapping(value="/api/v1/chat/stream",produces="application/x-ndjson")
    public void stream(@RequestBody Chat request,jakarta.servlet.http.HttpServletResponse response) throws java.io.IOException {
        EvaluationService.validate(request.message(),16000,"消息");
        var history=cn.acx.cognitive.ConversationHistory.validate(request.history());
        int limit=request.maxOutputTokens()==null?1024:request.maxOutputTokens();
        if(limit<1||limit>2048||request.reuseCache())throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"流式模式不支持缓存，且预算须为 1–2048");
        gateway.modelName(request.modelId());
        response.setContentType("application/x-ndjson;charset=UTF-8");
        response.setHeader("X-Accel-Buffering","no");
        var out=response.getOutputStream();
        var json=tools.jackson.databind.json.JsonMapper.builder().build();
        java.util.function.Consumer<Object> send=value->{
            try{out.write(json.writeValueAsBytes(value));out.write('\n');out.flush();}
            catch(java.io.IOException e){throw new java.io.UncheckedIOException(e);}
        };
        try{
            var result=gateway.stream(request.modelId(),cn.acx.cognitive.ConversationHistory.messages(history,request.message()),limit,
                delta->send.accept(Map.of("type","delta","text",delta)));
            send.accept(Map.of("type","done","result",result));
        }catch(java.io.UncheckedIOException disconnected){/* browser disconnected; gateway closes upstream and releases slots */}
        catch(ResponseStatusException e){
            send.accept(Map.of("type","error","status",e.getStatusCode().value(),"message",Objects.toString(e.getReason(),"流式推理失败")));
        }catch(RuntimeException e){
            send.accept(Map.of("type","error","status",502,"message","流式推理异常"));
        }
    }
    @PostMapping("/api/v1/evaluations/run") public Object run(@RequestBody EvaluationService.Request request){return evaluations.run(request);}
    @PostMapping("/api/v1/evaluations/equal-budget") public Object equalBudget(@RequestBody cn.acx.evaluation.EqualBudgetExperiment.Request request){return evaluations.runEqualBudget(request);}
    @GetMapping("/api/v1/evaluations/equal-budget") public Object equalBudgetHistory(@RequestParam(defaultValue="0") int page){return evaluations.equalBudgetHistory(page);}
    @GetMapping("/api/v1/evaluations/equal-budget/{id}") public Object equalBudgetDetail(@PathVariable UUID id){return evaluations.equalBudgetDetail(id);}
    @PostMapping("/api/v1/evaluations/equal-budget/{id}/delete") public Object deleteEqualBudget(@PathVariable UUID id){evaluations.deleteEqualBudget(id);return Map.of("deleted",true);}
    @GetMapping("/api/v1/evaluations/history") public Object history(){return evaluations.history();}
    @GetMapping("/v1/models") public Object compatibleModels(){
        return Map.of("object","list","data",gateway.list().stream().map(m->Map.of("id",m.id(),"object","model","owned_by","acx")).toList());
    }
    @PostMapping("/v1/chat/completions") public Object compatibleChat(@RequestBody Map<String,Object> request){
        if(!Set.of("model","messages","max_tokens","stream").containsAll(request.keySet()) ||
            Boolean.TRUE.equals(request.get("stream")) || !(request.get("model") instanceof String id) ||
            !(request.get("messages") instanceof List<?> raw) || raw.isEmpty() || raw.size()>50)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"仅支持非流式文本对话子集");
        List<Map<String,String>> messages=new ArrayList<>();int chars=0;
        for(Object item:raw) {
            if(!(item instanceof Map<?,?> m)||!Set.of("role","content").containsAll(m.keySet())
                || !(m.get("role") instanceof String role)|| !Set.of("system","user","assistant").contains(role)
                || !(m.get("content") instanceof String content))
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"不支持的消息格式");
            chars+=content.length();
            if(chars>32000) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"输入过长");
            messages.add(ModelGateway.message(role,content));
        }
        Object max=request.getOrDefault("max_tokens",512);
        if(!(max instanceof Integer limit)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"max_tokens 必须是整数");
        var answer=gateway.generate(id,messages,limit);
        Map<String,Object> response=new LinkedHashMap<>();
        response.put("id","chatcmpl-"+UUID.randomUUID());response.put("object","chat.completion");
        response.put("created",java.time.Instant.now().getEpochSecond());response.put("model",id);
        Map<String,Object> choice=new LinkedHashMap<>();choice.put("index",0);
        choice.put("message",ModelGateway.message("assistant",answer.content()));choice.put("finish_reason",answer.finishReason());
        response.put("choices",List.of(choice));
        Map<String,Long> usage=new LinkedHashMap<>();
        if(answer.tokens()!=null) usage.put("total_tokens",answer.tokens());
        if(answer.promptTokens()!=null) usage.put("prompt_tokens",answer.promptTokens());
        if(answer.completionTokens()!=null) usage.put("completion_tokens",answer.completionTokens());
        if(!usage.isEmpty()) response.put("usage",usage);
        return response;
    }
}
