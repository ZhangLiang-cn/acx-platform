package cn.acx.cognitive;

import cn.acx.evaluation.EvaluationService;
import cn.acx.model.ModelGateway;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/** Blind two-model comparison. Agreement is not evidence of factual correctness. */
@Service
public class IndependentComparisonService {
    private final ModelGateway gateway;
    private final java.util.concurrent.Semaphore slots=new java.util.concurrent.Semaphore(1);
    public IndependentComparisonService(ModelGateway gateway){this.gateway=gateway;}
    public record Request(String primaryId,String verifierId,String question,Integer maxOutputTokens,boolean consent){}
    public record Attempt(String modelId,String content,String outcome,Long tokens,long latencyMs,String error){}
    public record Result(String status,Attempt primary,Attempt verifier,Long totalTokens,int attemptedDispatches){}
    public Result compare(Request request){
        if(request==null||!request.consent())throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"须确认将同一问题发送给两个模型");
        EvaluationService.validate(request.question(),8000,"问题");
        EvaluationService.validate(request.primaryId(),120,"主模型");
        EvaluationService.validate(request.verifierId(),120,"复核模型");
        if(request.primaryId().equals(request.verifierId()))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"请选择两个不同的模型配置");
        int budget=request.maxOutputTokens()==null?512:request.maxOutputTokens();
        if(budget<32||budget>512)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"单次输出预算须为 32–512 Token");
        Object primary,verifier;
        synchronized(gateway){
            gateway.modelName(request.primaryId());gateway.modelName(request.verifierId());
            primary=gateway.configurationIdentity(request.primaryId());
            verifier=gateway.configurationIdentity(request.verifierId());
        }
        if(primary==null||verifier==null)throw new ResponseStatusException(HttpStatus.CONFLICT,"模型配置已变化，请重新选择");
        if(!slots.tryAcquire())throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,"已有独立比较运行中");
        try{
            var messages=List.of(ModelGateway.message("system","独立回答用户问题。不要推测其他模型的回答，明确不确定性。"),ModelGateway.message("user",request.question()));
            var a=attempt(request.primaryId(),primary,messages,budget);
            var b=attempt(request.verifierId(),verifier,messages,budget);
            String state=!"COMPLETE".equals(a.outcome())||!"COMPLETE".equals(b.outcome())?"INCONCLUSIVE":
                a.content().strip().equals(b.content().strip())?"EXACT_AGREEMENT":"DIFFERENT_OUTPUT";
            return new Result(state,a,b,CognitiveService.combineUsage(a.tokens(),b.tokens()),2);
        }finally{slots.release();}
    }
    private Attempt attempt(String id,Object identity,List<Map<String,String>> messages,int budget){
        long start=System.nanoTime();
        try{
            var answer=gateway.generateForConfiguration(id,identity,messages,budget);
            String content=Objects.requireNonNullElse(answer.content(),"");
            boolean encoding=OutputVerification.hasInvalidEncoding(content);
            boolean valid=!encoding&&OutputVerification.hasVisibleOutput(content)&&"stop".equals(answer.finishReason());
            return new Attempt(id,encoding?"":content,valid?"COMPLETE":"INVALID_OUTPUT",answer.tokens(),answer.latencyMs(),valid?null:"输出不完整或无效");
        }catch(ResponseStatusException e){
            return new Attempt(id,"","DISPATCH_ERROR",null,(System.nanoTime()-start)/1_000_000,
                Objects.toString(e.getReason(),"请求失败（HTTP "+e.getStatusCode().value()+"）"));
        }
    }
}
