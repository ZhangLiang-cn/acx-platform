package cn.acx.evaluation;

import java.util.*;
import cn.acx.cognitive.BudgetPolicyService;
import cn.acx.model.ModelGateway;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.stereotype.Service;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

/** Supervised model-specific pilot, not production certification. */
@Service
public class BudgetPilotService {
    private final JdbcTemplate jdbc;
    private final BudgetBatchEvidence evidence;
    private final BudgetPolicyService policies;
    private final ModelGateway gateway;
    private final JsonMapper json=JsonMapper.builder().build();
    public BudgetPilotService(JdbcTemplate jdbc,BudgetBatchEvidence evidence,BudgetPolicyService policies,ModelGateway gateway){
        this.jdbc=jdbc;this.evidence=evidence;this.policies=policies;this.gateway=gateway;
    }
    public record State(String modelId,UUID policyId,String fingerprint,int revision){}
    public record Change(String modelId,int expectedRevision,UUID datasetId,UUID firstBatch,UUID secondBatch,boolean consent,String note){}
    public record Event(int revision,UUID policyId,String fingerprint,String note,String createdAt){}
    public State current(String modelId){
        EvaluationService.validateExactText(modelId,200,"模型 ID");
        return jdbc.query("SELECT model_id,policy_id,fingerprint,revision FROM acx_budget_pilots WHERE model_id=?",
            (rs,n)->new State(rs.getString(1),rs.getObject(2,UUID.class),rs.getString(3),rs.getInt(4)),modelId)
            .stream().findFirst().orElse(new State(modelId,null,null,1));
    }
    static boolean compatible(BudgetBatchEvidence.Report a,BudgetBatchEvidence.Report b){
        return a.holdoutReady()&&b.holdoutReady()&&!a.batchId().equals(b.batchId())&&a.policyId().equals(b.policyId())&&
            a.modelId().equals(b.modelId())&&Objects.equals(a.fingerprint(),b.fingerprint())&&a.offset()==b.offset()&&a.planned()==b.planned();
    }
    public BudgetPolicyService.Allocation allocation(State state,String fingerprint,String level){
        if(state.policyId()==null)return null;
        if(!Objects.equals(state.fingerprint(),fingerprint))
            return new BudgetPolicyService.Allocation(BudgetPolicyService.baseline(level).tokens(),"PILOT_CONFIG_CHANGED_BASELINE");
        return new BudgetPolicyService.Allocation(BudgetPolicyService.allocation(policies.get(state.policyId()),level).tokens(),"SCOPED_PILOT:"+state.policyId());
    }
    @Transactional public State change(Change r){
        if(r==null||r.expectedRevision()<1||r.expectedRevision()==Integer.MAX_VALUE)throw bad("试点状态版本无效");
        EvaluationService.validateExactText(r.modelId(),200,"模型 ID");
        if("acx-auto".equals(r.modelId()))throw bad("试点必须绑定明确模型");
        EvaluationService.validateExactText(r.note(),500,"变更说明");
        boolean revoke=r.datasetId()==null&&r.firstBatch()==null&&r.secondBatch()==null;
        if(!revoke&&(!r.consent()||r.datasetId()==null||r.firstBatch()==null||r.secondBatch()==null||r.firstBatch().equals(r.secondBatch())))
            throw bad("启用试点须明确授权并选择两个不同的留出集批次");
        jdbc.update("INSERT INTO acx_budget_pilots(model_id) VALUES (?) ON CONFLICT DO NOTHING",r.modelId());
        jdbc.queryForObject("SELECT revision FROM acx_budget_pilots WHERE model_id=? FOR UPDATE",Integer.class,r.modelId());
        var before=current(r.modelId());
        if(before.revision()!=r.expectedRevision())throw conflict("试点状态已变更，请重新读取");
        if(revoke&&before.policyId()==null)return before;
        UUID target=null;String fingerprint=null;List<BudgetBatchEvidence.Report> snapshots=List.of();
        if(!revoke){
            var locked=jdbc.queryForList("SELECT id FROM acx_eval_batches WHERE dataset_id=? AND id IN (?,?) ORDER BY id FOR SHARE",r.datasetId(),r.firstBatch(),r.secondBatch());
            if(locked.size()!=2)throw conflict("留出集批次不存在");
            var a=evidence.report(r.datasetId(),r.firstBatch());var b=evidence.report(r.datasetId(),r.secondBatch());
            if(!compatible(a,b)||!a.modelId().equals(r.modelId()))throw conflict("两个留出集批次均须满足门槛且来源一致");
            fingerprint=ModelGateway.evaluationFingerprint(gateway.configurationIdentity(r.modelId()));
            if(fingerprint==null||!fingerprint.equals(a.fingerprint()))throw conflict("模型配置已改变，必须重新验证");
            target=a.policyId();snapshots=List.of(a,b);
        }
        int revision=before.revision()+1;
        jdbc.update("UPDATE acx_budget_pilots SET policy_id=?,fingerprint=?,revision=? WHERE model_id=?",target,fingerprint,revision,r.modelId());
        jdbc.update("INSERT INTO acx_budget_pilot_events(model_id,revision,policy_id,fingerprint,note,evidence) VALUES (?,?,?,?,?,CAST(? AS jsonb))",
            r.modelId(),revision,target,fingerprint,r.note().strip(),json.writeValueAsString(snapshots));
        return current(r.modelId());
    }
    public List<Event> history(String modelId){
        EvaluationService.validateExactText(modelId,200,"模型 ID");
        return jdbc.query("SELECT revision,policy_id,fingerprint,note,created_at::text FROM acx_budget_pilot_events WHERE model_id=? ORDER BY revision DESC LIMIT 50",
            (rs,n)->new Event(rs.getInt(1),rs.getObject(2,UUID.class),rs.getString(3),rs.getString(4),rs.getString(5)),modelId);
    }
    private static ResponseStatusException bad(String s){return new ResponseStatusException(HttpStatus.BAD_REQUEST,s);}
    private static ResponseStatusException conflict(String s){return new ResponseStatusException(HttpStatus.CONFLICT,s);}
}
