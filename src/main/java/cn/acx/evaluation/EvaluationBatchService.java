package cn.acx.evaluation;

import cn.acx.model.ModelGateway;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

@Service
@org.springframework.boot.sql.init.dependency.DependsOnDatabaseInitialization
public class EvaluationBatchService {
    public record Item(String question,String expected){}
    public record Create(String title,String modelId,Integer maxOutputTokens,List<Item> items){}
    private final JdbcTemplate jdbc;
    private final ModelGateway gateway;
    private final TransactionTemplate transactions;
    public EvaluationBatchService(JdbcTemplate jdbc,ModelGateway gateway,TransactionTemplate transactions){
        this.jdbc=jdbc;this.gateway=gateway;this.transactions=transactions;
    }
    public UUID create(Create input){
        if(input==null||input.items()==null||input.items().isEmpty()||input.items().size()>10)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"每批须包含 1–10 道题");
        EvaluationService.validateExactText(input.title(),120,"批次名称");
        EvaluationService.validateExactText(input.modelId(),200,"模型 ID");
        int budget=input.maxOutputTokens()==null?512:input.maxOutputTokens();
        if(budget<32||budget>512)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"单次输出预算须为 32 至 512 Token");
        for(var item:input.items()){
            if(item==null)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"题目不能为空");
            EvaluationService.validateExactText(item.question(),8000,"题目");
            EvaluationService.validateExactText(item.expected(),2000,"标准答案");
        }
        String name; Object identity;
        synchronized(gateway){name=gateway.modelName(input.modelId());identity=gateway.configurationIdentity(input.modelId());}
        String fingerprint=ModelGateway.evaluationFingerprint(identity);
        UUID id=UUID.randomUUID();
        transactions.executeWithoutResult(status->{
            jdbc.update("INSERT INTO acx_eval_batches(id,title,model_id,model_name,max_output_tokens,state,config_fingerprint) VALUES (?,?,?,?,?,'DRAFT',?)",
                id,input.title().strip(),input.modelId(),name,budget,fingerprint);
            int i=0;
            for(var item:input.items())jdbc.update("INSERT INTO acx_eval_batch_items(batch_id,item_no,question,expected,state) VALUES (?,?,?,?,'PENDING')",id,++i,item.question(),item.expected());
        });
        return id;
    }
    public List<Map<String,Object>> list(){
        return jdbc.queryForList("""
            SELECT b.*, (SELECT count(*) FROM acx_eval_batch_items i WHERE i.batch_id=b.id) AS item_count,
            (SELECT count(*) FROM acx_eval_batch_items i WHERE i.batch_id=b.id AND i.state='DONE') AS completed_count,
            (SELECT count(*) FROM acx_eval_batch_items i WHERE i.batch_id=b.id AND i.state='FAILED') AS failed_count,
            (SELECT count(*) FROM acx_eval_batch_items i WHERE i.batch_id=b.id AND i.state='PENDING') AS pending_count,
            (SELECT count(*) FROM acx_eval_batch_items i WHERE i.batch_id=b.id AND i.state='RUNNING') AS running_count
            FROM acx_eval_batches b ORDER BY b.created_at DESC,b.id LIMIT 50
            """);
    }
    public Map<String,Object> detail(UUID id){
        return transactions.execute(status->{
        var rows=jdbc.queryForList("SELECT * FROM acx_eval_batches WHERE id=? FOR UPDATE",id);
        if(rows.isEmpty())throw new ResponseStatusException(HttpStatus.NOT_FOUND,"评测批次不存在");
        var items=jdbc.queryForList("SELECT * FROM acx_eval_batch_items WHERE batch_id=? ORDER BY item_no",id);
        var results=jdbc.queryForList("""
            SELECT i.item_no,e.mode,e.passed,e.calls,e.tokens,e.latency_ms,e.error_code,e.outcome
            FROM acx_eval_batch_items i JOIN acx_eval_results e ON e.run_id=i.run_id
            WHERE i.batch_id=? ORDER BY i.item_no,e.mode
            """,id);
        results=new java.util.ArrayList<>(results);
        results.addAll(jdbc.queryForList("""
            SELECT i.item_no,'BUDGET_'||upper(s.side) AS mode,(s.stage->>'passed')::boolean AS passed,
                   1 AS calls,(s.stage->>'tokens')::bigint AS tokens,(s.stage->>'latencyMs')::bigint AS latency_ms,
                   s.stage->>'error' AS error_code,s.stage->>'outcome' AS outcome
            FROM acx_eval_batch_items i JOIN acx_budget_trial_runs t ON t.id=i.budget_trial_id
            CROSS JOIN LATERAL (VALUES ('baseline',t.report->'baseline'),('candidate',t.report->'candidate')) s(side,stage)
            WHERE i.batch_id=? ORDER BY i.item_no,s.side
            """,id));
        var grouped=new java.util.HashMap<Object,java.util.List<Map<String,Object>>>();
        for(var result:results)grouped.computeIfAbsent(result.get("item_no"),k->new java.util.ArrayList<>()).add(result);
        for(var item:items)item.put("results",grouped.getOrDefault(item.get("item_no"),java.util.List.of()));
        return Map.of("batch",rows.getFirst(),"items",items,"recoveries",jdbc.queryForList("SELECT recovery_no,pending_count,failed_count,recovered_at FROM acx_eval_batch_recoveries WHERE batch_id=? ORDER BY recovery_no DESC",id));
        });
    }
    void requireCurrentConfiguration(String modelId,String expectedFingerprint){
        String actual=ModelGateway.evaluationFingerprint(gateway.configurationIdentity(modelId));
        if(actual==null||!actual.equals(expectedFingerprint))
            throw new ResponseStatusException(HttpStatus.CONFLICT,"模型配置已改变，请重新创建实验草稿");
    }
    public void start(UUID id){
        if(jdbc.update("UPDATE acx_eval_batches SET state='READY',updated_at=now() WHERE id=? AND state IN ('DRAFT','PAUSED') AND EXISTS (SELECT 1 FROM acx_eval_batch_items WHERE batch_id=? AND state='PENDING')",id,id)==0)
            throw new ResponseStatusException(HttpStatus.CONFLICT,"批次不存在或当前不可启动");
    }
    /** Resume remaining items only; retain failed items and their uncertain billing history. */
    public void resumeRemaining(UUID id){
        transactions.executeWithoutResult(status->{
            if(jdbc.update("""
                UPDATE acx_eval_batches b SET state='READY',updated_at=now(),recovery_count=recovery_count+1,last_recovered_at=now()
                WHERE id=? AND state='FAILED'
                AND EXISTS (SELECT 1 FROM acx_eval_batch_items i WHERE i.batch_id=b.id AND i.state='PENDING')
                AND EXISTS (SELECT 1 FROM acx_eval_batch_items i WHERE i.batch_id=b.id AND i.state='FAILED')
                AND NOT EXISTS (SELECT 1 FROM acx_eval_batch_items i WHERE i.batch_id=b.id AND i.state='RUNNING')
                """,id)==0)
                throw new ResponseStatusException(HttpStatus.CONFLICT,"批次当前不可恢复或没有剩余题目");
            jdbc.update("""
                INSERT INTO acx_eval_batch_recoveries(batch_id,recovery_no,pending_count,failed_count,recovered_at)
                SELECT b.id,b.recovery_count,
                  (SELECT count(*) FROM acx_eval_batch_items i WHERE i.batch_id=b.id AND i.state='PENDING')::integer,
                  (SELECT count(*) FROM acx_eval_batch_items i WHERE i.batch_id=b.id AND i.state='FAILED')::integer,
                  b.last_recovered_at
                FROM acx_eval_batches b WHERE b.id=?
                """,id);
        });
    }
    public void pause(UUID id){
        if(jdbc.update("UPDATE acx_eval_batches SET state='PAUSED',updated_at=now() WHERE id=? AND state IN ('READY','RUNNING')",id)==0)
            throw new ResponseStatusException(HttpStatus.CONFLICT,"批次当前不可暂停");
    }
    public void cancel(UUID id){
        transactions.executeWithoutResult(status->{
            var rows=jdbc.queryForList("SELECT state FROM acx_eval_batches WHERE id=? FOR UPDATE",id);
            if(rows.isEmpty())throw new ResponseStatusException(HttpStatus.NOT_FOUND,"评测批次不存在");
            if(!Set.of("DRAFT","READY","PAUSED","FAILED").contains(rows.getFirst().get("state")) ||
                Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS (SELECT 1 FROM acx_eval_batch_items WHERE batch_id=? AND state='RUNNING')",Boolean.class,id)))
                throw new ResponseStatusException(HttpStatus.CONFLICT,"批次正在执行或已结束，请等待当前题目结束后再取消");
            jdbc.update("UPDATE acx_eval_batches SET state='CANCELLED',updated_at=now() WHERE id=?",id);
        });
    }
    public record Claim(UUID batchId,int itemNo,String modelId,String modelName,int budget,String question,String expected,String configFingerprint,UUID budgetPolicyId){
        public Claim(UUID batchId,int itemNo,String modelId,String modelName,int budget,String question,String expected,String configFingerprint){this(batchId,itemNo,modelId,modelName,budget,question,expected,configFingerprint,null);}
        public Claim(UUID batchId,int itemNo,String modelId,String modelName,int budget,String question,String expected){this(batchId,itemNo,modelId,modelName,budget,question,expected,null);}
    }
    private void expireClaims(){
        var expired=jdbc.queryForList("""
            SELECT b.id FROM acx_eval_batches b WHERE b.state IN ('RUNNING','PAUSED','READY')
            AND EXISTS (SELECT 1 FROM acx_eval_batch_items i WHERE i.batch_id=b.id AND i.state='RUNNING'
                AND (i.lease_until IS NULL OR i.lease_until<=now()))
            ORDER BY b.id FOR UPDATE SKIP LOCKED
            """);
        for(var row:expired){
            UUID id=(UUID)row.get("id");
            if(jdbc.update("""
                UPDATE acx_eval_batch_items SET state='FAILED',lease_until=NULL,error='执行租约已失效，结果及费用未知；请核对实验历史，不会自动重试'
                WHERE batch_id=? AND state='RUNNING' AND (lease_until IS NULL OR lease_until<=now())
                """,id)>0)jdbc.update("UPDATE acx_eval_batches SET state='FAILED',updated_at=now() WHERE id=?",id);
        }
    }
    public Claim claim(){
        return transactions.execute(status->{
            expireClaims();
            if(!EvaluationDispatchGate.canClaim(jdbc))return null;
            var batches=jdbc.queryForList("""
                SELECT * FROM acx_eval_batches b WHERE state='READY'
                AND EXISTS (SELECT 1 FROM acx_eval_batch_items i WHERE i.batch_id=b.id AND i.state='PENDING')
                AND NOT EXISTS (SELECT 1 FROM acx_eval_batch_items i WHERE i.batch_id=b.id AND i.state='RUNNING')
                ORDER BY created_at,id LIMIT 1 FOR UPDATE SKIP LOCKED
                """);
            if(batches.isEmpty())return null;
            var b=batches.getFirst();UUID id=(UUID)b.get("id");
            var i=jdbc.queryForList("SELECT * FROM acx_eval_batch_items WHERE batch_id=? AND state='PENDING' ORDER BY item_no LIMIT 1",id).getFirst();
            int no=((Number)i.get("item_no")).intValue();
            jdbc.update("UPDATE acx_eval_batches SET state='RUNNING',updated_at=now() WHERE id=?",id);
            jdbc.update("UPDATE acx_eval_batch_items SET state='RUNNING',lease_until=now()+interval '35 minutes' WHERE batch_id=? AND item_no=?",id,no);
            return new Claim(id,no,(String)b.get("model_id"),(String)b.get("model_name"),((Number)b.get("max_output_tokens")).intValue(),(String)i.get("question"),(String)i.get("expected"),(String)b.get("config_fingerprint"),(UUID)b.get("budget_policy_id"));
        });
    }
    public void finish(Claim c,UUID runId,String error){finishResult(c,runId,null,error);}
    public void finishBudgetTrial(Claim c,UUID trialId,String error){finishResult(c,null,trialId,error);}
    /** Only the database write phase is transactional. Never hold a lock during a provider call. */
    public void commitBudgetTrial(Claim c,BudgetPolicyExperiment.Request request,BudgetPolicyExperiment.Report report,BudgetTrialArchive archive){
        transactions.executeWithoutResult(status->{
            jdbc.queryForList("SELECT id FROM acx_eval_batches WHERE id=? FOR UPDATE",c.batchId());
            if(!Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM acx_eval_batch_items i JOIN acx_eval_batches b ON b.id=i.batch_id
                WHERE i.batch_id=? AND i.item_no=? AND i.state='RUNNING' AND i.lease_until>now()
                  AND b.budget_policy_id=? AND b.config_fingerprint=? AND b.model_id=? AND i.question=? AND i.expected=?)
                """,Boolean.class,c.batchId(),c.itemNo(),c.budgetPolicyId(),c.configFingerprint(),c.modelId(),c.question(),c.expected())))
                throw new ResponseStatusException(HttpStatus.CONFLICT,"专项批次租约或来源已失效；模型费用可能已产生");
            if(!Objects.equals(c.budgetPolicyId(),request.policyId())||!Objects.equals(c.budgetPolicyId(),report.policy().id())||
                !Objects.equals(c.configFingerprint(),report.configurationFingerprint())||!Objects.equals(c.modelId(),request.modelId())||
                !Objects.equals(c.modelId(),report.modelId())||!Objects.equals(c.question(),request.question())||!Objects.equals(c.expected(),request.expected()))
                throw new ResponseStatusException(HttpStatus.CONFLICT,"专项结果与固定来源不一致");
            var saved=archive.save(request,report);
            finishBudgetTrial(c,saved.id(),"OBSERVED_PAIR".equals(report.status())?null:"专项实验结果不可比较，已停止后续题目");
        });
    }
    private void finishResult(Claim c,UUID runId,UUID trialId,String error){
        transactions.executeWithoutResult(status->{
            jdbc.queryForList("SELECT id FROM acx_eval_batches WHERE id=? FOR UPDATE",c.batchId());
            if(jdbc.update("UPDATE acx_eval_batch_items SET state='FAILED',lease_until=NULL,error='执行租约已失效，结果及费用未知；请核对实验历史，不会自动重试' WHERE batch_id=? AND item_no=? AND state='RUNNING' AND (lease_until IS NULL OR lease_until<=now())",c.batchId(),c.itemNo())>0){
                jdbc.update("UPDATE acx_eval_batches SET state='FAILED',updated_at=now() WHERE id=?",c.batchId());return;
            }
            if(jdbc.update("UPDATE acx_eval_batch_items SET state=?,run_id=?,budget_trial_id=?,error=?,lease_until=NULL WHERE batch_id=? AND item_no=? AND state='RUNNING'",error==null?"DONE":"FAILED",runId,trialId,error,c.batchId(),c.itemNo())==0)return;
            jdbc.update("""
                UPDATE acx_eval_batches b SET updated_at=now(),state=CASE
                  WHEN CAST(? AS integer) IS NOT NULL THEN 'FAILED'
                  WHEN NOT EXISTS (SELECT 1 FROM acx_eval_batch_items i WHERE i.batch_id=b.id AND i.state='PENDING') AND EXISTS (SELECT 1 FROM acx_eval_batch_items i WHERE i.batch_id=b.id AND i.state='FAILED') THEN 'FAILED'
                  WHEN NOT EXISTS (SELECT 1 FROM acx_eval_batch_items i WHERE i.batch_id=b.id AND i.state='PENDING') THEN 'COMPLETED'
                  WHEN b.state='PAUSED' THEN 'PAUSED' ELSE 'READY' END WHERE b.id=?
                """,error==null?null:1,c.batchId());
        });
    }
}
