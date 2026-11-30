package cn.acx.evaluation;
import cn.acx.model.ModelGateway;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

@Service
public class EvaluationService {
    public static final String PROTOCOL_VERSION="exact-feedback-v1";
    public record Request(String modelId,String question,String expected,Integer maxOutputTokens) {
        public Request(String modelId,String question,String expected){this(modelId,question,expected,512);}
        public int budget(){return maxOutputTokens==null?512:maxOutputTokens;}
    }
    public record Result(String mode,String output,boolean passed,int calls,Long tokens,long latencyMs,String errorCode,String outcome) {
        public Result(String mode,String output,boolean passed,int calls,Long tokens,long latencyMs,String errorCode){
            this(mode,output,passed,calls,tokens,latencyMs,errorCode,legacyOutcome(passed,calls,errorCode));
        }
    }
    static String legacyOutcome(boolean passed,int calls,String error){
        if(error==null||error.isBlank())return passed?"PASSED":"ANSWER_MISMATCH";
        if(calls==0)return "REQUEST_REJECTED";
        if(error.equals("模型输出包含异常文本编码"))return "INVALID_ENCODING";
        if(error.equals("模型输出为空"))return "EMPTY_OUTPUT";
        if(error.equals("模型未报告结束原因，无法确认完整性")||error.startsWith("模型输出未正常结束："))return "INCOMPLETE_OUTPUT";
        return "PROVIDER_ERROR";
    }
    static String answerOutcome(ModelGateway.Answer answer,String expected){
        if(!"stop".equals(answer.finishReason()))return "INCOMPLETE_OUTPUT";
        if(cn.acx.cognitive.OutputVerification.hasInvalidEncoding(answer.content()))return "INVALID_ENCODING";
        if(!cn.acx.cognitive.OutputVerification.hasVisibleOutput(answer.content()))return "EMPTY_OUTPUT";
        return matches(answer.content(),expected)?"PASSED":"ANSWER_MISMATCH";
    }
    public record Run(UUID id,String modelId,String modelName,List<Result> results,int maxOutputTokens) {}
    private final ModelGateway gateway;
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    private final EqualBudgetArchive equalBudgetArchive;
    private final BudgetTrialArchive budgetTrialArchive;
    private final java.util.concurrent.Semaphore runs=new java.util.concurrent.Semaphore(1,true);
    public EvaluationService(ModelGateway gateway,JdbcTemplate jdbc,TransactionTemplate transactions) {
        this.gateway=gateway;this.jdbc=jdbc;this.transactions=transactions;this.equalBudgetArchive=new EqualBudgetArchive(jdbc);this.budgetTrialArchive=new BudgetTrialArchive(jdbc);
    }
    public static boolean matches(String actual,String expected) {
        return actual!=null && expected!=null && actual.strip().equals(expected.strip());
    }
    public static void validate(String value,int max,String label) {
        if(value==null || value.isBlank() || value.length()>max)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,label+"长度不合法");
    }
    public static void validateExactText(String value,int max,String label){
        validate(value,max,label);
        if(cn.acx.cognitive.OutputVerification.hasInvalidEncoding(value)||!cn.acx.cognitive.OutputVerification.hasVisibleOutput(value))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,label+"包含异常字符或无可见内容");
    }
    public EqualBudgetArchive.Stored runEqualBudget(EqualBudgetExperiment.Request request){
        EqualBudgetExperiment.validate(request);
        if(!runs.tryAcquire())throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,"已有评测运行中");
        try{var report=EqualBudgetExperiment.run(gateway,request);return equalBudgetArchive.save(request,report);}finally{runs.release();}
    }
    public BudgetTrialArchive.Stored runBudgetTrial(BudgetPolicyExperiment.Request request,cn.acx.cognitive.BudgetPolicyService policies){
        BudgetPolicyExperiment.validate(request);
        if(!runs.tryAcquire())throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,"已有评测运行中");
        try{var report=BudgetPolicyExperiment.run(gateway,policies.get(request.policyId()),request);return budgetTrialArchive.save(request,report);}finally{runs.release();}
    }
    public void runBudgetBatchClaim(EvaluationBatchService.Claim claim,EvaluationBatchService batches){
        var request=new BudgetPolicyExperiment.Request(claim.budgetPolicyId(),claim.modelId(),claim.question(),claim.expected(),true);
        String fingerprint=claim.configFingerprint();
        BudgetPolicyExperiment.validate(request);
        if(fingerprint==null)throw new ResponseStatusException(HttpStatus.CONFLICT,"专项批次缺少固定配置指纹");
        if(!runs.tryAcquire())throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,"已有评测运行中");
        try{
            var policy=new cn.acx.cognitive.BudgetPolicyService(jdbc).get(request.policyId());
            var report=BudgetPolicyExperiment.runPinned(gateway,policy,request,java.util.concurrent.ThreadLocalRandom.current().nextBoolean(),fingerprint);
            batches.commitBudgetTrial(claim,request,report,budgetTrialArchive);
        }finally{runs.release();}
    }
    public List<BudgetTrialArchive.Summary> budgetTrialHistory(UUID policyId,int page){return budgetTrialArchive.list(policyId,page);}
    public BudgetTrialArchive.Stored budgetTrialDetail(UUID id){return budgetTrialArchive.get(id);}
    public BudgetTrialArchive.Evidence budgetTrialEvidence(UUID policyId,String modelId,String fingerprint){return budgetTrialArchive.evidence(policyId,modelId,fingerprint);}
    public void deleteBudgetTrial(UUID id){budgetTrialArchive.delete(id);}
    public List<EqualBudgetArchive.Summary> equalBudgetHistory(int page){return equalBudgetArchive.list(page);}
    public EqualBudgetArchive.Stored equalBudgetDetail(UUID id){return equalBudgetArchive.get(id);}
    public void deleteEqualBudget(UUID id){equalBudgetArchive.delete(id);}
    public Run run(Request request) {return runForFingerprint(request,null);}
    public Run runForFingerprint(Request request,String expectedFingerprint) {
        if(request==null)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"缺少实验请求");
        validateExactText(request.modelId(),200,"模型 ID");
        validateExactText(request.question(),8000,"题目");validateExactText(request.expected(),2000,"标准答案");
        if(request.budget()<32 || request.budget()>512) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"单次输出预算须为 32 至 512 Token");
        Object identity; String modelName;
        synchronized(gateway){modelName=gateway.modelName(request.modelId());identity=gateway.configurationIdentity(request.modelId());}
        String fingerprint=ModelGateway.evaluationFingerprint(identity);
        if(expectedFingerprint!=null&&!expectedFingerprint.equals(fingerprint))throw new ResponseStatusException(HttpStatus.CONFLICT,"评测模型配置已变化，请创建新批次");
        if(!runs.tryAcquire()) throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,"已有评测运行中");
        try {
            UUID id=UUID.randomUUID();
            var results=List.of(execute(request,"DIRECT",identity),execute(request,"SKILL",identity),execute(request,"ACX",identity),execute(request,"RETRY_CONTROL",identity));
            transactions.executeWithoutResult(status -> {
                jdbc.update("INSERT INTO acx_eval_runs(id,model_id,model_name,question,expected,max_output_tokens,config_fingerprint,protocol_version) VALUES (?,?,?,?,?,?,?,?)",
                    id,request.modelId(),modelName,request.question(),request.expected(),request.budget(),fingerprint,PROTOCOL_VERSION);
                for(var row:results) jdbc.update("INSERT INTO acx_eval_results(run_id,mode,output,passed,calls,tokens,latency_ms,error_code,outcome) VALUES (?,?,?,?,?,?,?,?,?)",
                    id,row.mode(),row.output(),row.passed(),row.calls(),row.tokens(),row.latencyMs(),row.errorCode(),row.outcome());
            });
            return new Run(id,request.modelId(),modelName,results,request.budget());
        } finally { runs.release(); }
    }
    private Result execute(Request r,String mode,Object identity) {
        long start=System.nanoTime(); int calls=0; Long tokens=0L; String output="";
        List<Map<String,String>> messages=new ArrayList<>();
        if(!mode.equals("DIRECT")) messages.add(ModelGateway.message("system","仔细检查题目约束，在内部完成必要推理。只输出最终答案，不输出解释、Markdown 或多余标点。"));
        messages.add(ModelGateway.message("user",r.question()));
        try {
            calls++;
            var answer=gateway.generateForConfiguration(r.modelId(),identity,messages,r.budget());
            output=Objects.requireNonNullElse(answer.content(),""); tokens=add(tokens,answer.tokens());
            if((mode.equals("ACX")&&!completeMatch(answer,r.expected())) || mode.equals("RETRY_CONTROL")) {
                messages.add(ModelGateway.message("assistant",cn.acx.cognitive.OutputVerification.hasInvalidEncoding(output)?"":output));
                // Never reveal the expected answer; only binary external feedback.
                messages.add(ModelGateway.message("user",mode.equals("ACX")?"独立校验未通过。重新检查原题约束与答案格式，仅提交修正后的最终答案。":"再次独立检查原题约束与答案格式，仅提交最终答案。"));
                calls++;
                answer=gateway.generateForConfiguration(r.modelId(),identity,messages,r.budget());
                output=Objects.requireNonNullElse(answer.content(),""); tokens=add(tokens,answer.tokens());
            }
            return new Result(mode,cn.acx.cognitive.OutputVerification.hasInvalidEncoding(output)?"":output,completeMatch(answer,r.expected()),calls,tokens,(System.nanoTime()-start)/1_000_000, incompleteReason(answer),answerOutcome(answer,r.expected()));
        } catch(ResponseStatusException e) {
            boolean rejected=Set.of(400,404,409,429).contains(e.getStatusCode().value());
            if(rejected)calls--;
            return new Result(mode,cn.acx.cognitive.OutputVerification.hasInvalidEncoding(output)?"":output,false,calls,rejected?tokens:null,(System.nanoTime()-start)/1_000_000,(e.getReason()==null||e.getReason().isBlank())?"模型调用异常（HTTP "+e.getStatusCode().value()+"）":e.getReason(),rejected?"REQUEST_REJECTED":"PROVIDER_ERROR");
        }
    }
    static String incompleteReason(ModelGateway.Answer answer) {
        String reason=answer.finishReason();
        if(reason==null || reason.isBlank()) return "模型未报告结束原因，无法确认完整性";
        if(!reason.equals("stop")) return "模型输出未正常结束："+reason;
        if(cn.acx.cognitive.OutputVerification.hasInvalidEncoding(answer.content())) return "模型输出包含异常文本编码";
        if(!cn.acx.cognitive.OutputVerification.hasVisibleOutput(answer.content())) return "模型输出为空";
        return null;
    }
    static boolean completeMatch(ModelGateway.Answer answer,String expected) {
        return incompleteReason(answer)==null && matches(answer.content(),expected);
    }
    static Long add(Long a,Long b) {
        if(a==null||b==null||a<0||b<0) return null;
        try { return Math.addExact(a,b); } catch(ArithmeticException e) { return null; }
    }
    public List<Map<String,Object>> history() {
        return jdbc.queryForList("""
            SELECT r.id,r.created_at,r.model_id,r.model_name,r.question,r.expected,r.max_output_tokens,r.config_fingerprint,r.protocol_version,
              e.mode,e.output,e.passed,e.calls,e.tokens,e.latency_ms,e.error_code,e.outcome
            FROM (SELECT * FROM acx_eval_runs ORDER BY created_at DESC LIMIT 50) r
            JOIN acx_eval_results e ON r.id=e.run_id ORDER BY r.created_at DESC,e.mode
            """);
    }
}
