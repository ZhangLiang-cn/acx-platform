package cn.acx.evaluation;

import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Descriptive, provenance-checked batch evidence and development-only candidate ranking. */
@Service
public class BudgetBatchEvidence {
    private final JdbcTemplate jdbc;
    public BudgetBatchEvidence(JdbcTemplate jdbc){this.jdbc=jdbc;}
    public record Report(UUID batchId,UUID policyId,String modelId,String fingerprint,String split,int offset,String state,
        int planned,int valid,int knownTokens,int baselinePass,int candidatePass,int regressions,
        Double meanBaselineTokens,Double meanCandidateTokens,Double meanLatencyDelta,boolean complete,boolean holdoutReady){}
    record Row(UUID batchId,UUID policyId,String modelId,String fingerprint,String split,int offset,String state,
        boolean valid,boolean baselinePass,boolean candidatePass,Long baselineTokens,Long candidateTokens,Long baselineLatency,Long candidateLatency){}
    private static final String QUERY="""
        SELECT b.id,b.budget_policy_id,b.model_id,b.config_fingerprint,b.dataset_split,b.dataset_offset,b.state,
            t.id IS NOT NULL AND t.report->>'status'='OBSERVED_PAIR' AS valid,
            coalesce((t.report->'baseline'->>'passed')::boolean,false),coalesce((t.report->'candidate'->>'passed')::boolean,false),
            (t.report->'baseline'->>'tokens')::bigint,(t.report->'candidate'->>'tokens')::bigint,
            (t.report->'baseline'->>'latencyMs')::bigint,(t.report->'candidate'->>'latencyMs')::bigint
        FROM acx_eval_batches b JOIN acx_eval_datasets d ON d.id=b.dataset_id
        JOIN acx_eval_batch_items i ON i.batch_id=b.id
        LEFT JOIN LATERAL (
            SELECT question,expected FROM acx_eval_dataset_items WHERE dataset_id=b.dataset_id AND split=b.dataset_split
            ORDER BY item_no LIMIT 1 OFFSET (b.dataset_offset+i.item_no-1)
        ) original ON true
        LEFT JOIN acx_budget_trial_runs t ON t.id=i.budget_trial_id AND t.policy_id=b.budget_policy_id
            AND t.model_id=b.model_id AND t.config_fingerprint=b.config_fingerprint
            AND t.protocol=? AND t.question=i.question AND t.expected=i.expected
            AND b.dataset_fingerprint=d.fingerprint AND original.question=i.question AND original.expected=i.expected
            AND i.state='DONE' AND i.error IS NULL
        WHERE b.dataset_id=? AND b.budget_policy_id IS NOT NULL
        """;
    private static Row row(java.sql.ResultSet rs,int n)throws java.sql.SQLException{
        return new Row(rs.getObject(1,UUID.class),rs.getObject(2,UUID.class),rs.getString(3),rs.getString(4),rs.getString(5),rs.getInt(6),rs.getString(7),
            rs.getBoolean(8),rs.getBoolean(9),rs.getBoolean(10),rs.getObject(11,Long.class),rs.getObject(12,Long.class),rs.getObject(13,Long.class),rs.getObject(14,Long.class));
    }
    public Report report(UUID dataset,UUID batch){
        var rows=jdbc.query(QUERY+" AND b.id=? ORDER BY i.item_no",BudgetBatchEvidence::row,BudgetPolicyExperiment.PROTOCOL,dataset,batch);
        if(rows.isEmpty())throw new ResponseStatusException(HttpStatus.NOT_FOUND,"专项批次不存在");
        return aggregate(rows);
    }
    public List<Report> reports(UUID dataset){
        var rows=jdbc.query(QUERY+" AND b.id IN (SELECT id FROM acx_eval_batches WHERE dataset_id=? AND budget_policy_id IS NOT NULL ORDER BY created_at DESC,id DESC LIMIT 50) ORDER BY b.created_at DESC,b.id,i.item_no",BudgetBatchEvidence::row,BudgetPolicyExperiment.PROTOCOL,dataset,dataset);
        return grouped(rows);
    }
    private static List<Report> grouped(List<Row> rows){
        var groups=new LinkedHashMap<UUID,List<Row>>();
        for(var r:rows)groups.computeIfAbsent(r.batchId(),k->new ArrayList<>()).add(r);
        return groups.values().stream().map(BudgetBatchEvidence::aggregate).toList();
    }
    static Report aggregate(List<Row> rows){
        Row first=rows.getFirst();
        int valid=0,known=0,a=0,b=0,regressions=0,latencies=0;
        double ta=0,tb=0,lat=0;
        for(var r:rows){
            if(!r.valid())continue;
            valid++;if(r.baselinePass())a++;if(r.candidatePass())b++;
            if(r.baselinePass()&&!r.candidatePass())regressions++;
            if(r.baselineTokens()!=null&&r.candidateTokens()!=null&&r.baselineTokens()>=0&&r.candidateTokens()>=0){
                known++;ta+=r.baselineTokens();tb+=r.candidateTokens();
            }
            if(r.baselineLatency()!=null&&r.candidateLatency()!=null){latencies++;lat+=(double)r.candidateLatency()-r.baselineLatency();}
        }
        boolean complete="COMPLETED".equals(first.state())&&valid==rows.size();
        // Conservative descriptive gate, not statistical significance or global production activation.
        boolean ready="HOLDOUT".equals(first.split())&&complete&&rows.size()>=10&&known==valid&&regressions==0&&a>0&&b>=a&&ta>0&&tb<=ta*0.95;
        return new Report(first.batchId(),first.policyId(),first.modelId(),first.fingerprint(),first.split(),first.offset(),first.state(),
            rows.size(),valid,known,a,b,regressions,known==0?null:ta/known,known==0?null:tb/known,latencies==0?null:lat/latencies,complete,ready);
    }
    public record Recommendation(List<Report> candidates,List<Report> pareto,boolean truncated){}
    public Recommendation recommend(UUID dataset,String model,String fingerprint,int offset,int count){
        EvaluationService.validateExactText(model,200,"模型 ID");
        if(fingerprint==null||!fingerprint.matches("[0-9a-f]{64}")||offset<0||offset>99||count<1||count>10)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"专项比较范围或模型指纹无效");
        var rows=jdbc.query(QUERY+"""
            AND b.id IN (SELECT id FROM acx_eval_batches WHERE dataset_id=? AND budget_policy_id IS NOT NULL
                AND dataset_split='DEV' AND model_id=? AND config_fingerprint=? AND dataset_offset=?
                AND (SELECT count(*) FROM acx_eval_batch_items x WHERE x.batch_id=acx_eval_batches.id)=?
                ORDER BY created_at DESC,id DESC LIMIT 101)
            ORDER BY b.created_at DESC,b.id,i.item_no
            """,BudgetBatchEvidence::row,BudgetPolicyExperiment.PROTOCOL,dataset,dataset,model,fingerprint,offset,count);
        var all=grouped(rows);
        var candidates=all.stream().limit(100).filter(x->x.complete()&&x.knownTokens()==x.planned()&&x.regressions()==0&&x.candidatePass()>0).toList();
        return new Recommendation(candidates,front(candidates),all.size()>100);
    }
    static List<Report> front(List<Report> candidates){
        return candidates.stream().filter(a->candidates.stream().noneMatch(b->b!=a&&b.candidatePass()>=a.candidatePass()&&b.meanCandidateTokens()<=a.meanCandidateTokens()&&
            (b.candidatePass()>a.candidatePass()||b.meanCandidateTokens()<a.meanCandidateTokens())))
            .sorted(Comparator.comparingInt(Report::candidatePass).reversed().thenComparing(Report::meanCandidateTokens).thenComparing(Report::batchId)).toList();
    }
}
