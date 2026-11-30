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
    public record GateCheck(String code,boolean passed){}
    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.ALWAYS)
    public record Efficiency(int latencyPairs,Double baselineTokensPerSuccess,Double candidateTokensPerSuccess,Double unitSuccessSavingsPercent){}
    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.ALWAYS)
    public record PairDiagnostic(int ordinal,String outcome,String baselineTokens,String candidateTokens,String tokenDelta,Long baselineLatencyMs,Long candidateLatencyMs){}
    public record Diagnostics(int improvements,int regressions,Double tokenSavingsPercent,Double exactPairedP,List<GateCheck> checks,Efficiency efficiency,List<PairDiagnostic> pairs){
        public Diagnostics(int improvements,int regressions,Double tokenSavingsPercent,Double exactPairedP,List<GateCheck> checks){
            this(improvements,regressions,tokenSavingsPercent,exactPairedP,checks,null,List.of());
        }
    }
    public record Report(UUID batchId,UUID policyId,String modelId,String fingerprint,String split,int offset,String state,
        int planned,int valid,int knownTokens,int baselinePass,int candidatePass,int regressions,
        Double meanBaselineTokens,Double meanCandidateTokens,Double meanLatencyDelta,boolean complete,boolean holdoutReady,Diagnostics diagnostics){}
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
        var rows=jdbc.query(QUERY+" AND b.id IN (SELECT id FROM acx_eval_batches WHERE dataset_id=? AND budget_policy_id IS NOT NULL ORDER BY created_at DESC,id DESC LIMIT 50) ORDER BY b.created_at DESC,b.id DESC,i.item_no",BudgetBatchEvidence::row,BudgetPolicyExperiment.PROTOCOL,dataset,dataset);
        return grouped(rows);
    }
    private static List<Report> grouped(List<Row> rows){
        var groups=new LinkedHashMap<UUID,List<Row>>();
        for(var r:rows)groups.computeIfAbsent(r.batchId(),k->new ArrayList<>()).add(r);
        return groups.values().stream().map(BudgetBatchEvidence::aggregate).toList();
    }
    static Report aggregate(List<Row> rows){
        Row first=rows.getFirst();
        int valid=0,known=0,a=0,b=0,regressions=0,improvements=0,latencies=0;
        java.math.BigInteger ta=java.math.BigInteger.ZERO,tb=java.math.BigInteger.ZERO;
        double lat=0;
        for(var r:rows){
            if(!r.valid())continue;
            valid++;if(r.baselinePass())a++;if(r.candidatePass())b++;
            if(r.baselinePass()&&!r.candidatePass())regressions++;
            if(!r.baselinePass()&&r.candidatePass())improvements++;
            if(r.baselineTokens()!=null&&r.candidateTokens()!=null&&r.baselineTokens()>=0&&r.candidateTokens()>=0){
                known++;ta=ta.add(java.math.BigInteger.valueOf(r.baselineTokens()));tb=tb.add(java.math.BigInteger.valueOf(r.candidateTokens()));
            }
            if(r.baselineLatency()!=null&&r.candidateLatency()!=null&&r.baselineLatency()>=0&&r.candidateLatency()>=0){latencies++;lat+=(double)r.candidateLatency()-r.baselineLatency();}
        }
        boolean complete="COMPLETED".equals(first.state())&&valid==rows.size();
        // Conservative descriptive gate, not statistical significance or global production activation.
        boolean savings=ta.signum()>0&&tb.multiply(java.math.BigInteger.valueOf(100)).compareTo(ta.multiply(java.math.BigInteger.valueOf(95)))<=0;
        var checks=List.of(
            new GateCheck("HOLDOUT", "HOLDOUT".equals(first.split())),
            new GateCheck("MIN_QUESTIONS",rows.size()==10),
            new GateCheck("COMPLETE",complete),
            new GateCheck("KNOWN_USAGE",known==rows.size()),
            new GateCheck("BASELINE_PASS",a>0),
            new GateCheck("NO_REGRESSION",regressions==0&&b>=a),
            new GateCheck("TOKEN_SAVINGS",known==rows.size()&&savings));
        boolean ready=checks.stream().allMatch(GateCheck::passed);
        Double percent=complete&&known==rows.size()&&ta.signum()>0?new java.math.BigDecimal(ta.subtract(tb)).multiply(java.math.BigDecimal.valueOf(100))
            .divide(new java.math.BigDecimal(ta),java.math.MathContext.DECIMAL64).doubleValue():null;
        // Include all paired attempt usage, including wrong answers, in unit-success cost.
        // Suppress the metric unless the entire batch has finished with known paired usage.
        boolean fullUsage=complete&&known==rows.size();
        Double unitA=fullUsage&&a>0?ta.doubleValue()/a:null;
        Double unitB=fullUsage&&b>0?tb.doubleValue()/b:null;
        Double unitSavings=unitA!=null&&unitB!=null&&unitA>0?100.0*(1-unitB/unitA):null;
        var efficiency=new Efficiency(latencies,unitA,unitB,unitSavings);
        var diagnostics=new Diagnostics(improvements,regressions,percent,complete&&rows.size()<=10?exactPairedP(improvements,regressions):null,checks,efficiency,pairDiagnostics(rows));
        return new Report(first.batchId(),first.policyId(),first.modelId(),first.fingerprint(),first.split(),first.offset(),first.state(),
            rows.size(),valid,known,a,b,regressions,known==0?null:ta.doubleValue()/known,known==0?null:tb.doubleValue()/known,latencies==0?null:lat/latencies,complete,ready,diagnostics);
    }
    static List<PairDiagnostic> pairDiagnostics(List<Row> rows){
        var result=new ArrayList<PairDiagnostic>(Math.min(rows.size(),10));
        for(int i=0;i<Math.min(rows.size(),10);i++){
            var r=rows.get(i);
            if(!r.valid()){
                result.add(new PairDiagnostic(i+1,"UNVERIFIED",null,null,null,null,null));
                continue;
            }
            String outcome=r.baselinePass()?(r.candidatePass()?"BOTH_PASS":"REGRESSION"):(r.candidatePass()?"IMPROVEMENT":"BOTH_FAIL");
            Long a=r.baselineTokens(),b=r.candidateTokens();
            boolean known=a!=null&&b!=null&&a>=0&&b>=0;
            Long la=r.baselineLatency(),lb=r.candidateLatency();
            boolean latency=la!=null&&lb!=null&&la>=0&&lb>=0;
            result.add(new PairDiagnostic(i+1,outcome,known?a.toString():null,known?b.toString():null,
                known?java.math.BigInteger.valueOf(b).subtract(java.math.BigInteger.valueOf(a)).toString():null,
                latency?la:null,latency?lb:null));
        }
        return List.copyOf(result);
    }
    // Two-sided conditional exact McNemar test; descriptive only and not a promotion criterion.
    static double exactPairedP(int wins,int losses){
        int n=wins+losses;
        if(wins<0||losses<0||n>10)throw new IllegalArgumentException("Invalid paired counts");
        if(n==0)return 1;
        int tail=Math.min(wins,losses);
        long sum=1,choose=1;
        for(int k=1;k<=tail;k++){choose=choose*(n-k+1)/k;sum+=choose;}
        return Math.min(1,2.0*sum/(1L<<n));
    }
    public record Exclusions(int incomplete,int missingUsage,int regression,int noSuccess,int invalidMetrics){}
    public record RepeatSummary(UUID policyId,int batches,int eligibleBatches,Integer worstPass,Double worstMeanTokens,boolean comparable,Exclusions exclusions){
        public RepeatSummary(UUID policyId,int batches,int eligibleBatches,Integer worstPass,Double worstMeanTokens,boolean comparable){
            this(policyId,batches,eligibleBatches,worstPass,worstMeanTokens,comparable,null);
        }
    }
    public record Recommendation(List<Report> candidates,List<Report> pareto,boolean truncated,List<RepeatSummary> repeatSummaries,List<RepeatSummary> repeatPareto){}
    enum Exclusion { INCOMPLETE, MISSING_USAGE, REGRESSION, NO_SUCCESS, INVALID_METRICS }
    static Exclusion exclusion(Report r){
        if(!r.complete()||r.planned()<1||r.valid()!=r.planned())return Exclusion.INCOMPLETE;
        if(r.knownTokens()!=r.planned())return Exclusion.MISSING_USAGE;
        if(r.regressions()!=0)return Exclusion.REGRESSION;
        if(r.candidatePass()==0)return Exclusion.NO_SUCCESS;
        if(r.candidatePass()<0||r.candidatePass()>r.planned()||r.meanCandidateTokens()==null||!Double.isFinite(r.meanCandidateTokens())||r.meanCandidateTokens()<0)
            return Exclusion.INVALID_METRICS;
        return null;
    }
    static boolean eligible(Report r){return exclusion(r)==null;}
    /** Every selected-window run is retained; a failed or unfinished run cannot silently disappear. */
    static List<RepeatSummary> repeatSummaries(List<Report> all,boolean truncated){
        var groups=new LinkedHashMap<UUID,List<Report>>();
        for(var r:all)groups.computeIfAbsent(r.policyId(),k->new ArrayList<>()).add(r);
        return groups.entrySet().stream().map(e->{
            var runs=e.getValue();
            var eligible=runs.stream().filter(BudgetBatchEvidence::eligible).toList();
            boolean comparable=!truncated&&runs.size()>=2&&eligible.size()==runs.size();
            Integer worstPass=eligible.isEmpty()?null:eligible.stream().mapToInt(Report::candidatePass).min().orElseThrow();
            Double worstTokens=eligible.isEmpty()?null:eligible.stream().mapToDouble(Report::meanCandidateTokens).max().orElseThrow();
            var counts=new EnumMap<Exclusion,Integer>(Exclusion.class);
            for(var run:runs){var reason=exclusion(run);if(reason!=null)counts.merge(reason,1,Integer::sum);}
            var exclusions=new Exclusions(counts.getOrDefault(Exclusion.INCOMPLETE,0),counts.getOrDefault(Exclusion.MISSING_USAGE,0),
                counts.getOrDefault(Exclusion.REGRESSION,0),counts.getOrDefault(Exclusion.NO_SUCCESS,0),counts.getOrDefault(Exclusion.INVALID_METRICS,0));
            return new RepeatSummary(e.getKey(),runs.size(),eligible.size(),worstPass,worstTokens,comparable,exclusions);
        }).toList();
    }
    static List<RepeatSummary> repeatFront(List<RepeatSummary> summaries){
        var candidates=summaries.stream().filter(RepeatSummary::comparable).toList();
        return candidates.stream().filter(a->candidates.stream().noneMatch(b->b!=a&&b.worstPass()>=a.worstPass()&&b.worstMeanTokens()<=a.worstMeanTokens()&&
            (b.worstPass()>a.worstPass()||b.worstMeanTokens()<a.worstMeanTokens())))
            .sorted(Comparator.comparingInt(RepeatSummary::worstPass).reversed().thenComparing(RepeatSummary::worstMeanTokens).thenComparing(RepeatSummary::policyId)).toList();
    }
    public Recommendation recommend(UUID dataset,String model,String fingerprint,int offset,int count){
        EvaluationService.validateExactText(model,200,"模型 ID");
        if(fingerprint==null||!fingerprint.matches("[0-9a-f]{64}")||offset<0||offset>99||count<1||count>10)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"专项比较范围或模型指纹无效");
        var rows=jdbc.query(QUERY+"""
            AND b.id IN (SELECT id FROM acx_eval_batches WHERE dataset_id=? AND budget_policy_id IS NOT NULL
                AND dataset_split='DEV' AND model_id=? AND config_fingerprint=? AND dataset_offset=?
                AND (SELECT count(*) FROM acx_eval_batch_items x WHERE x.batch_id=acx_eval_batches.id)=?
                ORDER BY created_at DESC,id DESC LIMIT 101)
            ORDER BY b.created_at DESC,b.id DESC,i.item_no
            """,BudgetBatchEvidence::row,BudgetPolicyExperiment.PROTOCOL,dataset,dataset,model,fingerprint,offset,count);
        var all=grouped(rows);
        boolean truncated=all.size()>100;
        var window=all.stream().limit(100).toList();
        var candidates=window.stream().filter(BudgetBatchEvidence::eligible).toList();
        var repeats=repeatSummaries(window,truncated);
        return new Recommendation(candidates,front(candidates),truncated,repeats,repeatFront(repeats));
    }
    static List<Report> front(List<Report> candidates){
        return candidates.stream().filter(a->candidates.stream().noneMatch(b->b!=a&&b.candidatePass()>=a.candidatePass()&&b.meanCandidateTokens()<=a.meanCandidateTokens()&&
            (b.candidatePass()>a.candidatePass()||b.meanCandidateTokens()<a.meanCandidateTokens())))
            .sorted(Comparator.comparingInt(Report::candidatePass).reversed().thenComparing(Report::meanCandidateTokens).thenComparing(Report::batchId)).toList();
    }
}
