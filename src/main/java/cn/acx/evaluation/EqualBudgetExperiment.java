package cn.acx.evaluation;

import cn.acx.cognitive.OutputVerification;
import cn.acx.model.ModelGateway;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Experimental oracle feedback vs blind revision, with a shared first answer. Not production verification. */
public final class EqualBudgetExperiment {
    public static final String PROTOCOL="shared-first-equal-cap-v1";
    private EqualBudgetExperiment(){}
    public record Request(String modelId,String question,String expected,int totalOutputBudget,boolean consent){}
    public record Stage(String output,String outcome,boolean passed,Long tokens,Long completionTokens,long latencyMs,String error){}
    public record Report(String protocol,String modelId,String configurationFingerprint,int firstBudget,int revisionBudget,
        int perPathOutputCap,int experimentOutputCap,int attemptedCalls,Stage initial,Stage feedback,Stage blind,
        Long experimentTokens,Long feedbackPathTokens,Long blindPathTokens,String status){}
    static void validate(Request request){
        if(request==null||!request.consent())throw bad("须确认执行最多三次模型调用");
        EvaluationService.validate(request.modelId(),120,"模型");
        EvaluationService.validate(request.question(),8000,"题目");
        EvaluationService.validate(request.expected(),2000,"标准答案");
        if(request.totalOutputBudget()<64||request.totalOutputBudget()>1024)throw bad("每路径输出预算须为64至1024 Token");
        if(OutputVerification.hasInvalidEncoding(request.question())||OutputVerification.hasInvalidEncoding(request.expected())||
            !OutputVerification.hasVisibleOutput(request.question())||!OutputVerification.hasVisibleOutput(request.expected()))throw bad("题目或答案无有效文本");
    }
    static Report run(ModelGateway gateway,Request r){
        Object identity=gateway.configurationIdentity(r.modelId());
        String fingerprint=ModelGateway.evaluationFingerprint(identity);
        if(fingerprint==null)throw new ResponseStatusException(HttpStatus.CONFLICT,"模型未配置或配置已变化");
        int first=r.totalOutputBudget()/2,second=r.totalOutputBudget()-first;
        var initialMessages=List.of(ModelGateway.message("system","仔细检查题目约束，只输出最终答案。"),ModelGateway.message("user",r.question()));
        var initial=attempt(gateway,r.modelId(),r.expected(),identity,initialMessages,first);
        if(!valid(initial))return new Report(PROTOCOL,r.modelId(),fingerprint,first,second,r.totalOutputBudget(),first+2*second,1,initial,null,null,initial.tokens(),null,null,"INCONCLUSIVE");
        var base=new ArrayList<>(initialMessages);
        base.add(ModelGateway.message("assistant",initial.output()));
        var feedbackMessages=new ArrayList<>(base);
        feedbackMessages.add(ModelGateway.message("user",initial.passed()?"标准答案比对通过。再次核查原题约束，只输出最终答案。":"标准答案比对未通过。再次核查原题约束，只输出最终答案。"));
        var blindMessages=new ArrayList<>(base);
        blindMessages.add(ModelGateway.message("user","未提供标准答案比对结果。再次核查原题约束，只输出最终答案。"));
        // No automatic retry or selection using the expected answer; both final answers are scored.
        var feedback=attempt(gateway,r.modelId(),r.expected(),identity,feedbackMessages,second);
        var blind=attempt(gateway,r.modelId(),r.expected(),identity,blindMessages,second);
        return new Report(PROTOCOL,r.modelId(),fingerprint,first,second,r.totalOutputBudget(),first+2*second,3,initial,feedback,blind,
            EvaluationService.add(EvaluationService.add(initial.tokens(),feedback.tokens()),blind.tokens()),
            EvaluationService.add(initial.tokens(),feedback.tokens()),EvaluationService.add(initial.tokens(),blind.tokens()),
            valid(feedback)&&valid(blind)?"COMPARABLE":"INCONCLUSIVE");
    }
    private static boolean valid(Stage s){return "PASSED".equals(s.outcome())||"ANSWER_MISMATCH".equals(s.outcome());}
    static Stage attempt(ModelGateway gateway,String modelId,String expected,Object identity,List<Map<String,String>> messages,int limit){
        long start=System.nanoTime();
        try{
            var answer=gateway.generateForConfiguration(modelId,identity,messages,limit);
            String outcome=OutputVerification.hasInvalidEncoding(answer.content())?"INVALID_ENCODING":EvaluationService.answerOutcome(answer,expected);
            if(answer.completionTokens()!=null&&answer.completionTokens()>limit)outcome="OUTPUT_CAP_EXCEEDED";
            String text=OutputVerification.hasInvalidEncoding(answer.content())?"":Objects.toString(answer.content(),"");
            String error="OUTPUT_CAP_EXCEEDED".equals(outcome)?"供应商报告的输出 Token 超过请求上限":"INVALID_ENCODING".equals(outcome)?"模型输出包含异常文本编码":EvaluationService.incompleteReason(answer);
            Long tokens=answer.tokens()!=null&&answer.tokens()>=0?answer.tokens():null;
            Long completion=answer.completionTokens()!=null&&answer.completionTokens()>=0?answer.completionTokens():null;
            return new Stage(text,outcome,"PASSED".equals(outcome),tokens,completion,answer.latencyMs(),error);
        }catch(ResponseStatusException e){
            return new Stage("","DISPATCH_ERROR",false,null,null,(System.nanoTime()-start)/1_000_000,
                Objects.toString(e.getReason(),"请求失败（HTTP "+e.getStatusCode().value()+"）"));
        }
    }
    private static ResponseStatusException bad(String message){return new ResponseStatusException(HttpStatus.BAD_REQUEST,message);}
}
