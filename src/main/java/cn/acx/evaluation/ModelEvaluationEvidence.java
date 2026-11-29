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
    public record Profile(String modelId,String modelName,Summary direct,Summary enhanced,Summary retryControl){}
    public List<Profile> profiles(){
        var result=new ArrayList<Profile>();
        for(var m:gateway.list()){
            var rows=jdbc.query("""
                SELECT e.mode,e.outcome,e.passed,e.calls,e.error_code,e.tokens,e.latency_ms
                FROM (SELECT id,created_at FROM acx_eval_runs
                    WHERE model_id=? AND model_name=? AND created_at>=now()-interval '30 days'
                    ORDER BY created_at DESC,id DESC LIMIT 100) r
                JOIN acx_eval_results e ON e.run_id=r.id
                WHERE e.mode IN ('DIRECT','ACX','RETRY_CONTROL')
                """,(rs,n)->Map.entry(rs.getString(1),new Sample(rs.getString(2),rs.getBoolean(3),rs.getInt(4),rs.getString(5),rs.getObject(6,Long.class),rs.getLong(7))),m.id(),m.name());
            var groups=new HashMap<String,List<Sample>>();
            for(var row:rows)groups.computeIfAbsent(row.getKey(),k->new ArrayList<>()).add(row.getValue());
            result.add(new Profile(m.id(),m.name(),summarize(groups.getOrDefault("DIRECT",List.of())),summarize(groups.getOrDefault("ACX",List.of())),summarize(groups.getOrDefault("RETRY_CONTROL",List.of()))));
        }
        return List.copyOf(result);
    }
    static Summary summarize(List<Sample> samples){
        int valid=0,passed=0,known=0,knownLatency=0;
        double tokens=0,latency=0;
        for(var row:samples){
            // Exclude legacy/unknown outcomes and inconsistent records, not just provider failures.
            if(row.calls()<1||row.calls()>2||row.errorCode()!=null&&!row.errorCode().isBlank()||
                !(row.passed()?"PASSED":"ANSWER_MISMATCH").equals(row.outcome()))continue;
            valid++;if(row.passed())passed++;
            if(row.tokens()!=null&&row.tokens()>=0){known++;tokens+=row.tokens();}
            if(row.latencyMs()>=0){knownLatency++;latency+=row.latencyMs();}
        }
        Double rate=valid==0?null:(double)passed/valid;
        return new Summary(samples.size(),valid,passed,valid-passed,samples.size()-valid,known,rate,
            valid==0?null:wilsonLower(passed,valid),known==0?null:tokens/known,
            knownLatency==0?null:latency/knownLatency,valid==0?"NONE":valid<20?"LIMITED":"DESCRIPTIVE");
    }
    static double wilsonLower(int passed,int n){
        if(n<=0||passed<0||passed>n)throw new IllegalArgumentException("Invalid counts");
        if(passed==0)return 0;
        double z=1.959963984540054,p=(double)passed/n,z2=z*z;
        return Math.max(0,(p+z2/(2*n)-z*Math.sqrt(p*(1-p)/n+z2/(4.0*n*n)))/(1+z2/n));
    }
}
