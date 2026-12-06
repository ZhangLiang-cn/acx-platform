package cn.acx.cognitive;

import java.io.IOException;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

/** No request text or provider credentials cross the process boundary. */
@Component
public final class CognitiveGraph {
    private static final JsonMapper JSON=JsonMapper.builder().build();
    private static final int MAX_OUTPUT=1024;
    private static final Set<String> REASONS=Set.of("OUTPUT_BUDGET","INVALID_OUTPUT","MISSING_EVIDENCE","HIGH_COMPLEXITY");
    private final Semaphore capacity=new Semaphore(4);
    private final boolean enabled;
    private final String python;
    private final java.io.File directory;

    public CognitiveGraph(@Value("${acx.cognitive.engine:java}") String engine,
                         @Value("${acx.cognitive.python:/opt/acx-python/bin/python}") String python,
                         @Value("${acx.cognitive.directory:/opt/acx-runtime}") String directory) {
        if(!Set.of("java","langgraph").contains(engine))throw new IllegalArgumentException("Unknown ACX cognitive engine");
        this.enabled="langgraph".equals(engine);
        this.python=python;
        this.directory=new java.io.File(directory);
    }

    public boolean enabled(){return enabled;}

    record Decision(String action,String reason) {}

    Decision decide(String phase,boolean arithmetic,boolean review,boolean adaptive,boolean escalation,
                    boolean exceeds,boolean invalid,boolean missing,boolean complex) {
        if(!capacity.tryAcquire())throw unavailable();
        Process process=null;
        try {
            var launcher=new ProcessBuilder(python,"-E","-s","-B","-m","acx_graph")
                .directory(directory).redirectError(ProcessBuilder.Redirect.DISCARD);
            // Do not inherit provider keys, tracing flags, proxy config or service credentials.
            launcher.environment().clear();
            launcher.environment().put("PATH","/usr/bin:/bin");
            launcher.environment().put("LANG","C.UTF-8");
            process=launcher.start();
            try(var input=process.getOutputStream()){
                input.write(JSON.writeValueAsBytes(Map.of("version",1,"phase",phase,"arithmeticEligible",arithmetic,
                    "review",review,"adaptiveReflection",adaptive,"allowEscalation",escalation,
                    "exceedsBudget",exceeds,"invalidOutput",invalid,"missingEvidence",missing,"highComplexity",complex)));
            }
            if(!process.waitFor(5,TimeUnit.SECONDS)||process.exitValue()!=0)throw unavailable();
            byte[] raw;
            try(var output=process.getInputStream()){raw=output.readNBytes(MAX_OUTPUT+1);}
            if(raw.length>MAX_OUTPUT)throw unavailable();
            var body=JSON.readTree(raw);
            if(body==null||!body.isObject()||body.size()!=3||!body.path("version").isIntegralNumber()||
                body.path("version").asInt()!=1||!body.path("action").isTextual()||!body.has("reason"))
                throw unavailable();
            String action=body.path("action").asString();
            var reasonNode=body.path("reason");
            String reason=reasonNode.isNull()?null:reasonNode.asString();
            if((!reasonNode.isNull()&&!reasonNode.isTextual())||
                (reason!=null&&(!"REVIEW".equals(action)||!adaptive||!REASONS.contains(reason))))throw unavailable();
            boolean allowed=switch(action){
                case "GENERATE" -> "ENTRY".equals(phase);
                case "CALCULATE" -> "ENTRY".equals(phase)&&arithmetic;
                case "FINISH" -> "DRAFT".equals(phase);
                case "REVIEW" -> "DRAFT".equals(phase)&&(review||adaptive)&&!escalation;
                case "ESCALATE" -> "DRAFT".equals(phase)&&escalation&&!review&&!adaptive;
                default -> false;
            };
            if(!allowed)throw unavailable();
            return new Decision(action,reason);
        }catch(IOException|tools.jackson.core.JacksonException e){
            throw unavailable();
        }catch(InterruptedException e){
            Thread.currentThread().interrupt();
            throw unavailable();
        }finally{
            if(process!=null&&process.isAlive())process.destroyForcibly();
            capacity.release();
        }
    }

    private static ResponseStatusException unavailable(){
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"ACX LangGraph 决策引擎不可用；没有发起额外模型调用");
    }
}
