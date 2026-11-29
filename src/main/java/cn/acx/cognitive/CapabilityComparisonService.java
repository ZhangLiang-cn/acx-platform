package cn.acx.cognitive;

import cn.acx.evaluation.EvaluationService;
import cn.acx.model.ModelGateway;
import java.util.*;
import java.util.concurrent.Semaphore;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/** Same registered configuration and single-call output cap; not equal billed cost. */
@Service
public class CapabilityComparisonService {
 private final ModelGateway gateway;
 private final CognitiveService cognitive;
 private final Semaphore slots=new Semaphore(1);
 public CapabilityComparisonService(ModelGateway gateway,CognitiveService cognitive){this.gateway=gateway;this.cognitive=cognitive;}
 public record Request(String modelId,String question,Integer maxOutputTokens,String expected,boolean confirmed){}
 public record Attempt(String content,String status,Boolean exactMatch,Long tokens,long latencyMs,List<String> skills,List<String> stages,String error){}
 public record Report(String modelId,String fingerprint,int maxOutputTokens,int attemptedPaths,Attempt baseline,Attempt enhanced,String outcome){}
 static void validate(Request r){
  if(r==null||!r.confirmed())throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"请确认最多两次真实推理调用");
  EvaluationService.validateExactText(r.modelId(),200,"模型");
  EvaluationService.validateExactText(r.question(),8000,"问题");
  if(r.expected()!=null&&!r.expected().isBlank())EvaluationService.validateExactText(r.expected(),2000,"标准答案");
  if(r.maxOutputTokens()==null||r.maxOutputTokens()<32||r.maxOutputTokens()>1024)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"单次输出上限为32至1024词元");
 }
 static boolean complete(String output,String finish,Long completion,int cap){return "stop".equals(finish)&&OutputVerification.hasVisibleOutput(output)&&!OutputVerification.hasInvalidEncoding(output)&&!OutputVerification.exceedsOutputCap(completion,cap);}
 private static Attempt result(String content,String finish,Long completion,Long tokens,long latency,List<String> skills,List<String> stages,Request r){
  boolean valid=complete(content,finish,completion,r.maxOutputTokens());
  Boolean matched=valid&&r.expected()!=null&&!r.expected().isBlank()?EvaluationService.matches(content,r.expected()):null;
  return new Attempt(OutputVerification.hasInvalidEncoding(content)?"":Objects.toString(content,""),valid?"COMPLETE":"INVALID_OUTPUT",matched,tokens!=null&&tokens>=0?tokens:null,Math.max(0,latency),skills,stages,valid?null:"输出不完整或超出报告预算");
 }
 private static Attempt failed(long started,ResponseStatusException e){return new Attempt("","DISPATCH_ERROR",null,null,(System.nanoTime()-started)/1_000_000,List.of(),List.of(),"请求未正常完成（HTTP "+e.getStatusCode().value()+"）");}
 public Report compare(Request r){
  validate(r);
  Object identity=gateway.configurationIdentity(r.modelId());String fingerprint=ModelGateway.evaluationFingerprint(identity);
  if(fingerprint==null)throw new ResponseStatusException(HttpStatus.CONFLICT,"测试模型未配置");
  if(!slots.tryAcquire())throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,"已有能力对照运行中");
  try{
   Attempt baseline,enhanced;long started=System.nanoTime();
   try{var a=gateway.generateForConfiguration(r.modelId(),identity,List.of(ModelGateway.message("user",r.question())),r.maxOutputTokens());
    baseline=result(a.content(),a.finishReason(),a.completionTokens(),a.tokens(),a.latencyMs(),List.of(),List.of("原始模型直接推理"),r);
   }catch(ResponseStatusException e){baseline=failed(started,e);}
   started=System.nanoTime();
   try{var a=cognitive.runPinned(new CognitiveService.Request(r.modelId(),r.question(),List.of(),false,false,false,r.maxOutputTokens()),identity);
    enhanced=result(a.content(),a.finishReason(),a.completionTokens(),a.tokens(),a.latencyMs(),a.skills(),a.stages(),r);
   }catch(ResponseStatusException e){enhanced=failed(started,e);}
   String outcome=!"COMPLETE".equals(baseline.status())||!"COMPLETE".equals(enhanced.status())?"INCONCLUSIVE":baseline.exactMatch()==null||enhanced.exactMatch()==null?"MANUAL_REVIEW":baseline.exactMatch().equals(enhanced.exactMatch())?"TIE":enhanced.exactMatch()?"IMPROVED":"REGRESSED";
   return new Report(r.modelId(),fingerprint,r.maxOutputTokens(),2,baseline,enhanced,outcome);
  }finally{slots.release();}
 }
}
