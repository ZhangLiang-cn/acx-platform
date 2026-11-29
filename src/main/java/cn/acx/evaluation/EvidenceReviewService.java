package cn.acx.evaluation;

import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

/** Conservative evidence review; no authority to change runtime strategies. */
@Service
public class EvidenceReviewService {
    public static final String POLICY="holdout-review-v1";
    private final JdbcTemplate jdbc;
    private final DatasetRepeatEvidence evidence;
    private final JsonMapper json=JsonMapper.builder().build();
    public EvidenceReviewService(JdbcTemplate jdbc,DatasetRepeatEvidence evidence){this.jdbc=jdbc;this.evidence=evidence;}
    public record Check(String code,boolean passed){}
    public record Gate(String policy,boolean eligible,List<Check> checks,DatasetRepeatEvidence.Report evidence){}
    public record Request(String decision,String note){}
    public record Review(UUID id,String createdAt,String decision,String note,Gate snapshot){}
    public Gate gate(UUID dataset,UUID group){
        var report=evidence.report(dataset,group);
        var metadata=jdbc.queryForMap("""
            SELECT count(DISTINCT (model_id,model_name,config_fingerprint,dataset_fingerprint,dataset_split,dataset_offset,max_output_tokens)) AS configurations,
                   bool_and(dataset_split='HOLDOUT' AND config_fingerprint IS NOT NULL) AS holdout
            FROM acx_eval_batches WHERE dataset_id=? AND dataset_group_id=?
            """,dataset,group);
        return assess(Boolean.TRUE.equals(metadata.get("holdout"))&&((Number)metadata.get("configurations")).longValue()==1,report);
    }
    static Gate assess(boolean consistentHoldout,DatasetRepeatEvidence.Report r){
        var p=r.pooled();
        var checks=List.of(new Check("CONSISTENT_HOLDOUT",consistentHoldout),
            new Check("TEN_DISTINCT_QUESTIONS",r.distinctPlannedQuestions()>=10),
            new Check("TWO_REPEATS",r.repeats().size()>=2),
            new Check("FULL_VALID_COVERAGE","COMPLETE".equals(r.status())&&r.fullyObservedQuestions()==r.distinctPlannedQuestions()&&p.validPairs()==p.runs()),
            new Check("FIVE_POINT_GAIN",r.questionMeanDelta()!=null&&r.questionMeanDelta()>=0.05),
            new Check("FULL_TOKEN_COVERAGE",p.validPairs()>0&&p.knownTokenPairs()==p.validPairs()),
            new Check("TOKEN_PER_SUCCESS_NOT_HIGHER",p.enhancedTokensPerSuccess()!=null&&p.controlTokensPerSuccess()!=null&&p.enhancedTokensPerSuccess()<=p.controlTokensPerSuccess()));
        return new Gate(POLICY,checks.stream().allMatch(Check::passed),checks,r);
    }
    @Transactional
    public Review review(UUID dataset,UUID group,Request request){
        if(request==null||!Set.of("ACCEPT_EVIDENCE","REJECT_EVIDENCE").contains(Objects.toString(request.decision(),"")))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"审核决定不合法");
        EvaluationService.validateExactText(request.note(),1000,"审核意见");
        // Recompute from server evidence; never trust client-supplied scores or snapshots.
        var gate=gate(dataset,group);
        if("ACCEPT_EVIDENCE".equals(request.decision())&&!gate.eligible())
            throw new ResponseStatusException(HttpStatus.CONFLICT,"证据未达到审核门禁，不允许通过");
        UUID id=UUID.randomUUID();
        String created=jdbc.queryForObject("""
            INSERT INTO acx_eval_group_reviews(id,dataset_id,group_id,decision,note,snapshot)
            VALUES (?,?,?,?,?,CAST(? AS jsonb)) RETURNING created_at::text
            """,String.class,id,dataset,group,request.decision(),request.note().strip(),json.writeValueAsString(gate));
        return new Review(id,created,request.decision(),request.note().strip(),gate);
    }
    public List<Review> history(UUID dataset,UUID group){
        return jdbc.query("""
            SELECT id,created_at::text,decision,note,snapshot::text FROM acx_eval_group_reviews
            WHERE dataset_id=? AND group_id=? ORDER BY created_at DESC,id DESC LIMIT 20
            """,(rs,n)->new Review(rs.getObject(1,UUID.class),rs.getString(2),rs.getString(3),rs.getString(4),json.readValue(rs.getString(5),Gate.class)),dataset,group);
    }
}
