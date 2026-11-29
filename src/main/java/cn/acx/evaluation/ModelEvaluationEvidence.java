package cn.acx.evaluation;

import cn.acx.model.ModelGateway;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/** Descriptive evaluation evidence, not a production routing eligibility rule. */
@Service
public class ModelEvaluationEvidence {
    private final JdbcTemplate jdbc;
    private final ModelGateway gateway;
    public ModelEvaluationEvidence(JdbcTemplate jdbc,ModelGateway gateway){this.jdbc=jdbc;this.gateway=gateway;}
    public record Sample(String outcome,boolean passed,int calls,String errorCode,Long tokens,long latencyMs){}
    public record Summary(int total,int valid,int passed,int mismatch,int excluded,int knownTokens,
                          Double passRate,Double wilsonLower95,Double meanTokens,Double meanLatencyMs,String evidenceLevel){}
    public record Profile(String modelId,String modelName,Summary direct,Summary enhanced,Summary retryControl,PairedEvaluationEvidence.Summary paired){}
    private record EvidenceRow(String modelId,UUID runId,String mode,Sample sample){}
    public List<Profile> profiles(){
        List<ModelGateway.ModelView> models;
        var fingerprints=new HashMap<String,String>();
        synchronized(gateway){
            models=gateway.list();
            for(var m:models)fingerprints.put(m.id(),ModelGateway.evaluationFingerprint(gateway.configurationIdentity(m.id())));
        }
        if(models.isEmpty())return List.of();
        // Bound each configured model to 100 recent runs in a single database round trip.
        String values=String.join(",",Collections.nCopies(models.size(),"(CAST(? AS text),CAST(? AS text),CAST(? AS text))"));
        var args=new ArrayList<Object>();
        for(var m:models){args.add(m.id());args.add(m.name());args.add(fingerprints.get(m.id()));}
        args.add(EvaluationService.PROTOCOL_VERSION);args.add(512);
        var rows=jdbc.query("""
            WITH configured(model_id,model_name,config_fingerprint) AS (VALUES %s)
            SELECT m.model_id,r.id,e.mode,e.outcome,e.passed,e.calls,e.error_code,e.tokens,e.latency_ms
            FROM configured m
            CROSS JOIN LATERAL (
                SELECT id FROM acx_eval_runs
                WHERE model_id=m.model_id AND model_name=m.model_name
                  AND config_fingerprint=m.config_fingerprint AND protocol_version=? AND max_output_tokens=?
                  AND created_at>=now()-interval '30 days' AND created_at<=now()
                ORDER BY created_at DESC,id DESC LIMIT 100
            ) r
            LEFT JOIN acx_eval_results e ON e.run_id=r.id AND e.mode IN ('DIRECT','ACX','RETRY_CONTROL')
            """.formatted(values),(rs,n)->new EvidenceRow(rs.getString(1),rs.getObject(2,UUID.class),rs.getString(3),
                new Sample(rs.getString(4),rs.getBoolean(5),rs.getInt(6),rs.getString(7),rs.getObject(8,Long.class),rs.getLong(9))),args.toArray());
        var byModel=new HashMap<String,Map<String,List<Sample>>>();
        var pairs=new HashMap<String,Map<UUID,Map<String,Sample>>>();
        for(var row:rows){
            var run=pairs.computeIfAbsent(row.modelId(),k->new HashMap<>()).computeIfAbsent(row.runId(),k->new HashMap<>());
            if(row.mode()==null)continue;
            run.put(row.mode(),row.sample());
            byModel.computeIfAbsent(row.modelId(),k->new HashMap<>()).computeIfAbsent(row.mode(),k->new ArrayList<>()).add(row.sample());
        }
        var result=new ArrayList<Profile>();
        for(var m:models){
            var groups=byModel.getOrDefault(m.id(),Map.of());
            result.add(new Profile(m.id(),m.name(),summarize(groups.getOrDefault("DIRECT",List.of()),"DIRECT"),
                summarize(groups.getOrDefault("ACX",List.of()),"ACX"),summarize(groups.getOrDefault("RETRY_CONTROL",List.of()),"RETRY_CONTROL"),
                PairedEvaluationEvidence.summarize(pairs.getOrDefault(m.id(),Map.of()).values())));
        }
        return List.copyOf(result);
    }
    static Summary summarize(List<Sample> samples){return summarize(samples,"ACX");}
    static Summary summarize(List<Sample> samples,String mode){
        int valid=0,passed=0,known=0,knownLatency=0;
        double tokens=0,latency=0;
        for(var row:samples){
            // Exclude legacy/unknown outcomes and inconsistent records, not just provider failures.
            if(!valid(row)||("DIRECT".equals(mode)&&row.calls()!=1)||("RETRY_CONTROL".equals(mode)&&row.calls()!=2))continue;
            valid++;if(row.passed())passed++;
            if(row.tokens()!=null&&row.tokens()>=0){known++;tokens+=row.tokens();}
            if(row.latencyMs()>=0){knownLatency++;latency+=row.latencyMs();}
        }
        Double rate=valid==0?null:(double)passed/valid;
        return new Summary(samples.size(),valid,passed,valid-passed,samples.size()-valid,known,rate,
            valid==0?null:wilsonLower(passed,valid),known==0?null:tokens/known,
            knownLatency==0?null:latency/knownLatency,valid==0?"NONE":valid<20?"LIMITED":"DESCRIPTIVE");
    }
    static boolean valid(Sample row){return row!=null&&row.calls()>=1&&row.calls()<=2&&(row.errorCode()==null||row.errorCode().isBlank())&&(row.passed()?"PASSED":"ANSWER_MISMATCH").equals(row.outcome());}
    static double wilsonLower(int passed,int n){
        if(n<=0||passed<0||passed>n)throw new IllegalArgumentException("Invalid counts");
        if(passed==0)return 0;
        double z=1.959963984540054,p=(double)passed/n,z2=z*z;
        return Math.max(0,(p+z2/(2*n)-z*Math.sqrt(p*(1-p)/n+z2/(4.0*n*n)))/(1+z2/n));
    }
}
