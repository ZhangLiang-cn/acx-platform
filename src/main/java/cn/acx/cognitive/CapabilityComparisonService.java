package cn.acx.cognitive;

import cn.acx.evaluation.EvaluationService;
import cn.acx.model.ModelGateway;
import java.util.*;
import java.util.concurrent.Semaphore;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/** Same-model bounded comparison, optionally including an independent reference model.
 * Equal requested output cap is not equal input usage or billed cost.
 */
@Service
public class CapabilityComparisonService {
 private final ModelGateway gateway;
 private final CognitiveService cognitive;
 private final Semaphore slots=new Semaphore(1);
 public CapabilityComparisonService(ModelGateway gateway,CognitiveService cognitive){this.gateway=gateway;this.cognitive=cognitive;}
 public record Request(String modelId,String question,Integer maxOutputTokens,String expected,boolean confirmed,boolean reflection,String referenceModelId){
  public Request(String modelId,String question,Integer maxOutputTokens,String expected,boolean confirmed){this(modelId,question,maxOutputTokens,expected,confirmed,false,null);}
  boolean referenceRequested(){return referenceModelId!=null&&!referenceModelId.isBlank();}
 }
 public record Attempt(String content,String status,Boolean exactMatch,Long tokens,long latencyMs,List<String> skills,List<String> stages,String error,Integer calls){}
 public record Report(String modelId,String fingerprint,int maxOutputTokens,int attemptedPaths,Attempt baseline,Attempt enhanced,String outcome,boolean reflection,int enhancedPerCallCap,int maxCallAttempts,String referenceModelId,String referenceFingerprint,Attempt reference){}
 static int enhancedCap(int total,boolean reflection){return reflection?total/2:total;}
 static int maxCalls(boolean reflection,boolean reference){return (reflection?3:2)+(reference?1:0);}
 static void validate(Request r){
  if(r==null||!r.confirmed())throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"请确认真实推理调用");
  EvaluationService.validateExactText(r.modelId(),200,"模型");
  EvaluationService.validateExactText(r.question(),8000,"问题");
  if(r.expected()!=null&&!r.expected().isBlank())EvaluationService.validateExactText(r.expected(),2000,"标准答案");
  if(r.maxOutputTokens()==null||r.maxOutputTokens()<32||r.maxOutputTokens()>1024||r.reflection()&&r.maxOutputTokens()<64)
   throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"每路径输出上限须为32至1024词元，反思模式至少64词元");
  if(r.referenceRequested()){
   EvaluationService.validateExactText(r.referenceModelId(),200,"参考模型");
   if(r.modelId().equals(r.referenceModelId()))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"参考模型必须为不同配置");
  }
 }
 static boolean complete(String output,String finish,Long completion,int cap){return "stop".equals(finish)&&OutputVerification.hasVisibleOutput(output)&&!OutputVerification.hasInvalidEncoding(output)&&!OutputVerification.exceedsOutputCap(completion,cap);}
 private static Attempt result(String content,String finish,Long completion,Long tokens,long latency,List<String> skills,List<String> stages,Request r,boolean attemptsValid,int calls){
  boolean valid=attemptsValid&&complete(content,finish,completion,r.maxOutputTokens());
  Boolean matched=valid&&r.expected()!=null&&!r.expected().isBlank()?EvaluationService.matches(content,r.expected()):null;
  return new Attempt(OutputVerification.hasInvalidEncoding(content)?"":Objects.toString(content,""),valid?"COMPLETE":"INVALID_OUTPUT",matched,tokens!=null&&tokens>=0?tokens:null,Math.max(0,latency),skills,stages,valid?null:"输出不完整、复核失败或超出报告预算",calls);
 }
 private static Attempt failed(long started,ResponseStatusException e){return new Attempt("","DISPATCH_ERROR",null,null,(System.nanoTime()-started)/1_000_000,List.of(),List.of(),"请求未正常完成（HTTP "+e.getStatusCode().value()+"）",null);}
 private Attempt direct(String model,Object identity,Request r){
  long started=System.nanoTime();
  try{var a=gateway.generateForConfiguration(model,identity,List.of(ModelGateway.message("user",r.question())),r.maxOutputTokens());
   return result(a.content(),a.finishReason(),a.completionTokens(),a.tokens(),a.latencyMs(),List.of(),List.of("原始模型直接推理"),r,true,1);
  }catch(ResponseStatusException e){return failed(started,e);}
 }
 private Attempt enhanced(Request r,Object identity){
  long started=System.nanoTime();
  try{
   int cap=enhancedCap(r.maxOutputTokens(),r.reflection());
   var req=new CognitiveService.Request(r.modelId(),r.question(),List.of(),false,false,r.reflection(),cap);
   var a=cognitive.runPinned(req,identity);
   boolean valid=a.calls()>=1&&a.calls()<=(r.reflection()?2:1)&&!"FAILED".equals(a.reviewStatus())&&
     !"FAILED".equals(a.verification().status())&&a.attempts()!=null&&a.attempts().size()==a.calls()&&
     a.attempts().stream().allMatch(at->!OutputVerification.exceedsOutputCap(at.completionTokens(),cap));
   return result(a.content(),a.finishReason(),a.completionTokens(),a.tokens(),a.latencyMs(),a.skills(),a.stages(),r,valid,a.calls());
  }catch(ResponseStatusException e){return failed(started,e);}
 }
 public Report compare(Request r){
  validate(r);
  Object identity=gateway.configurationIdentity(r.modelId());String fingerprint=ModelGateway.evaluationFingerprint(identity);
  if(fingerprint==null)throw new ResponseStatusException(HttpStatus.CONFLICT,"测试模型未配置");
  Object referenceIdentity=r.referenceRequested()?gateway.configurationIdentity(r.referenceModelId()):null;
  String referenceFingerprint=r.referenceRequested()?ModelGateway.evaluationFingerprint(referenceIdentity):null;
  if(r.referenceRequested()&&referenceFingerprint==null)throw new ResponseStatusException(HttpStatus.CONFLICT,"参考模型未配置");
  if(!slots.tryAcquire())throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,"已有能力对照运行中");
  try{
   Attempt baseline=direct(r.modelId(),identity,r),enhanced=enhanced(r,identity);
   Attempt reference=r.referenceRequested()?direct(r.referenceModelId(),referenceIdentity,r):null;
   String outcome=!"COMPLETE".equals(baseline.status())||!"COMPLETE".equals(enhanced.status())?"INCONCLUSIVE":baseline.exactMatch()==null||enhanced.exactMatch()==null?"MANUAL_REVIEW":baseline.exactMatch().equals(enhanced.exactMatch())?"TIE":enhanced.exactMatch()?"IMPROVED":"REGRESSED";
   return new Report(r.modelId(),fingerprint,r.maxOutputTokens(),r.referenceRequested()?3:2,baseline,enhanced,outcome,r.reflection(),enhancedCap(r.maxOutputTokens(),r.reflection()),maxCalls(r.reflection(),r.referenceRequested()),r.referenceRequested()?r.referenceModelId():null,referenceFingerprint,reference);
  }finally{slots.release();}
 }
}
