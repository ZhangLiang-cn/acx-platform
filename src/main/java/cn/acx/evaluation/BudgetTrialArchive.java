package cn.acx.evaluation;

import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

/** Server-generated immutable reports. Descriptive evidence, not a promotion gate. */
public final class BudgetTrialArchive {
    private static final int WINDOW=100;
    private final JdbcTemplate jdbc;
    private final JsonMapper json=JsonMapper.builder().build();
    public BudgetTrialArchive(JdbcTemplate jdbc){this.jdbc=jdbc;}
    public record Stored(UUID id,String createdAt,String question,String expected,BudgetPolicyExperiment.Report report){}
    public record Summary(UUID id,String createdAt,String modelId,String configurationFingerprint,String status,int baselineCap,int candidateCap){}
    public record Evidence(int attempts,int observedPairs,int inconclusive,int distinctQuestions,int conflictingQuestions,
        int knownTokenPairs,int candidateWins,int baselineWins,Double accuracyDelta,Double meanTokenDelta,
        Double meanLatencyDelta,boolean windowTruncated){}
    public Stored save(BudgetPolicyExperiment.Request request,BudgetPolicyExperiment.Report report){
        UUID id=UUID.randomUUID();
        String at=jdbc.queryForObject("""
            INSERT INTO acx_budget_trial_runs(id,policy_id,model_id,config_fingerprint,protocol,question,expected,report)
            VALUES (?,?,?,?,?,?,?,CAST(? AS jsonb)) RETURNING created_at::text
            """,String.class,id,request.policyId(),report.modelId(),report.configurationFingerprint(),report.protocol(),request.question(),request.expected(),json.writeValueAsString(report));
        return new Stored(id,at,request.question(),request.expected(),report);
    }
    public List<Summary> list(UUID policyId,int page){
        if(page<0||page>200)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"页码须为0至200");
        return jdbc.query("""
            SELECT id,created_at::text,model_id,config_fingerprint,report->>'status',
                   (report->>'baselineCap')::integer,(report->>'candidateCap')::integer
            FROM acx_budget_trial_runs WHERE policy_id=? ORDER BY created_at DESC,id DESC LIMIT 50 OFFSET ?
            """,(rs,n)->new Summary(rs.getObject(1,UUID.class),rs.getString(2),rs.getString(3),rs.getString(4),rs.getString(5),rs.getInt(6),rs.getInt(7)),policyId,page*50);
    }
    private Stored row(java.sql.ResultSet rs,int n)throws java.sql.SQLException{
        return new Stored(rs.getObject(1,UUID.class),rs.getString(2),rs.getString(3),rs.getString(4),json.readValue(rs.getString(5),BudgetPolicyExperiment.Report.class));
    }
    public Stored get(UUID id){
        return jdbc.query("SELECT id,created_at::text,question,expected,report::text FROM acx_budget_trial_runs WHERE id=?",this::row,id)
            .stream().findFirst().orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"专项实验不存在"));
    }
    public void delete(UUID id){
        try{
            if(jdbc.update("DELETE FROM acx_budget_trial_runs WHERE id=?",id)==0)throw new ResponseStatusException(HttpStatus.NOT_FOUND,"专项实验不存在");
        }catch(org.springframework.dao.DataIntegrityViolationException e){
            throw new ResponseStatusException(HttpStatus.CONFLICT,"专项实验已关联批次，不能删除来源记录");
        }
    }
    public Evidence evidence(UUID policyId,String modelId,String fingerprint){
        EvaluationService.validateExactText(modelId,200,"模型 ID");
        if(fingerprint==null||!fingerprint.matches("[0-9a-f]{64}"))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"模型配置指纹不合法");
        var rows=jdbc.query("""
            SELECT id,created_at::text,question,expected,report::text FROM acx_budget_trial_runs
            WHERE policy_id=? AND model_id=? AND config_fingerprint=? AND protocol=?
            ORDER BY created_at DESC,id DESC LIMIT 101
            """,this::row,policyId,modelId,fingerprint,BudgetPolicyExperiment.PROTOCOL);
        return summarize(rows.subList(0,Math.min(WINDOW,rows.size())),rows.size()>WINDOW);
    }
    static Evidence summarize(List<Stored> rows,boolean truncated){
        var answers=new HashMap<String,Set<String>>();
        for(var row:rows)answers.computeIfAbsent(row.question().strip(),k->new HashSet<>()).add(row.expected().strip());
        int conflicts=(int)answers.values().stream().filter(v->v.size()>1).count();
        int observed=0,known=0,candidateWins=0,baselineWins=0;
        double tokens=0,latency=0;
        var questions=new HashSet<String>();
        for(var row:rows){
            var r=row.report();
            String question=row.question().strip();
            if(answers.get(question).size()!=1||!"OBSERVED_PAIR".equals(r.status()))continue;
            observed++;questions.add(question);
            if(r.candidate().passed()&&!r.baseline().passed())candidateWins++;
            if(r.baseline().passed()&&!r.candidate().passed())baselineWins++;
            if(r.tokenDelta()!=null){known++;tokens+=r.tokenDelta();}
            latency+=(double)r.candidate().latencyMs()-r.baseline().latencyMs();
        }
        return new Evidence(rows.size(),observed,rows.size()-observed,questions.size(),conflicts,known,candidateWins,baselineWins,
            observed==0?null:(double)(candidateWins-baselineWins)/observed,known==0?null:tokens/known,observed==0?null:latency/observed,truncated);
    }
}
