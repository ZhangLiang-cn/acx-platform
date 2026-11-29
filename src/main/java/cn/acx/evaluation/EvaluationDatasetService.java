package cn.acx.evaluation;

import java.util.*;
import java.nio.charset.StandardCharsets;
import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.text.Normalizer;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.stereotype.Service;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

@Service
public class EvaluationDatasetService {
    public record Item(String split,String question,String expected){}
    public record Create(String title,List<Item> items){}
    public record Summary(UUID id,String title,String fingerprint,String createdAt,int devCount,int holdoutCount){}
    public record BatchRequest(String modelId,int maxOutputTokens,String split,int offset,int count,int repeats){}
    public record BatchResult(UUID datasetId,UUID groupId,String fingerprint,String split,int offset,int count,int repeats,List<UUID> batchIds,int maxCallAttempts,long requestedOutputCap){}
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    private final EvaluationBatchService batches;
    public EvaluationDatasetService(JdbcTemplate jdbc,TransactionTemplate transactions,EvaluationBatchService batches){
        this.jdbc=jdbc;this.transactions=transactions;this.batches=batches;
    }
    private static ResponseStatusException bad(String message){return new ResponseStatusException(HttpStatus.BAD_REQUEST,message);}
    private static String split(String value){
        if(!"DEV".equals(value)&&!"HOLDOUT".equals(value))throw bad("测试集分区须为 DEV 或 HOLDOUT");
        return value;
    }
    static List<Item> validate(Create request){
        if(request==null||request.items()==null||request.items().isEmpty()||request.items().size()>100)throw bad("测试集须含1至100题");
        EvaluationService.validateExactText(request.title(),120,"测试集名称");
        var seen=new HashSet<String>();
        for(var item:request.items()){
            if(item==null)throw bad("题目不能为空");
            split(item.split());
            EvaluationService.validateExactText(item.question(),8000,"题目");
            EvaluationService.validateExactText(item.expected(),2000,"标准答案");
            String key=Normalizer.normalize(item.question(),Normalizer.Form.NFKC).strip().replaceAll("(?U)\\s+"," ");
            if(!seen.add(key))throw bad("存在重复题目（包括跨分区重复）");
        }
        return List.copyOf(request.items());
    }
    static String fingerprint(List<Item> items){
        try{
            var hash=MessageDigest.getInstance("SHA-256");
            put(hash,"acx-exact-dataset-v1");
            for(var item:items){put(hash,item.split());put(hash,item.question());put(hash,item.expected());}
            return HexFormat.of().formatHex(hash.digest());
        }catch(java.security.NoSuchAlgorithmException e){throw new IllegalStateException(e);}
    }
    private static void put(MessageDigest hash,String text){
        byte[] data=text.getBytes(StandardCharsets.UTF_8);
        hash.update(ByteBuffer.allocate(4).putInt(data.length).array());hash.update(data);
    }
    public Summary create(Create request){
        var items=validate(request);String fingerprint=fingerprint(items);UUID id=UUID.randomUUID();
        return transactions.execute(status->{
            jdbc.execute("LOCK TABLE acx_eval_datasets IN SHARE ROW EXCLUSIVE MODE");
            Long total=jdbc.queryForObject("SELECT count(*) FROM acx_eval_datasets",Long.class);
            if(total!=null&&total>=100)throw new ResponseStatusException(HttpStatus.CONFLICT,"最多保留100个测试集");
            jdbc.update("INSERT INTO acx_eval_datasets(id,title,fingerprint) VALUES (?,?,?)",id,request.title().strip(),fingerprint);
            int no=0;
            for(var item:items)jdbc.update("INSERT INTO acx_eval_dataset_items(dataset_id,item_no,split,question,expected) VALUES (?,?,?,?,?)",id,++no,item.split(),item.question(),item.expected());
            return get(id);
        });
    }
    private static final String SUMMARIES="""
        SELECT d.id,d.title,d.fingerprint,d.created_at::text,
            count(i.item_no) FILTER(WHERE i.split='DEV')::integer,
            count(i.item_no) FILTER(WHERE i.split='HOLDOUT')::integer
        FROM acx_eval_datasets d LEFT JOIN acx_eval_dataset_items i ON d.id=i.dataset_id
        """;
    private static Summary summary(java.sql.ResultSet rs,int n)throws java.sql.SQLException{
        return new Summary(rs.getObject(1,UUID.class),rs.getString(2),rs.getString(3),rs.getString(4),rs.getInt(5),rs.getInt(6));
    }
    public List<Summary> list(){return jdbc.query(SUMMARIES+" GROUP BY d.id ORDER BY d.created_at DESC,d.id DESC",EvaluationDatasetService::summary);}
    private Summary get(UUID id){
        return jdbc.query(SUMMARIES+" WHERE d.id=? GROUP BY d.id",EvaluationDatasetService::summary,id)
            .stream().findFirst().orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"测试集不存在"));
    }
    public BatchResult createBatches(UUID id,BatchRequest request){
        if(request==null||request.offset()<0||request.offset()>99||request.count()<1||request.count()>10||
            request.repeats()<1||request.repeats()>3||request.maxOutputTokens()<32||request.maxOutputTokens()>512)
            throw bad("每批1至10题，重复1至3次，预算32至512 Token");
        EvaluationService.validate(request.modelId(),200,"模型");
        String partition=split(request.split());
        return transactions.execute(status->{
            // Prevent deletion while snapshots are copied into draft batches.
            var locked=jdbc.queryForList("SELECT id FROM acx_eval_datasets WHERE id=? FOR KEY SHARE",id);
            if(locked.isEmpty())throw new ResponseStatusException(HttpStatus.NOT_FOUND,"测试集不存在");
            var dataset=get(id);
            var items=jdbc.query("""
                SELECT question,expected FROM acx_eval_dataset_items WHERE dataset_id=? AND split=?
                ORDER BY item_no LIMIT ? OFFSET ?
                """,(rs,n)->new EvaluationBatchService.Item(rs.getString(1),rs.getString(2)),id,partition,request.count(),request.offset());
            if(items.size()!=request.count())throw bad("所选范围超过分区题数");
            UUID groupId=UUID.randomUUID();
            var ids=new ArrayList<UUID>();
            Map<String,Object> pinned=null;
            for(int repeat=1;repeat<=request.repeats();repeat++){
                String suffix=" / "+partition+" / "+(request.offset()+1)+"+"+request.count()+" / R"+repeat;
                int end=Math.min(dataset.title().length(),120-suffix.length());
                if(end>0&&Character.isHighSurrogate(dataset.title().charAt(end-1)))end--;
                String name=dataset.title().substring(0,end)+suffix;
                UUID batch=batches.create(new EvaluationBatchService.Create(name,request.modelId(),request.maxOutputTokens(),items));
                var configuration=jdbc.queryForMap("SELECT model_name,config_fingerprint FROM acx_eval_batches WHERE id=?",batch);
                if(configuration.get("config_fingerprint")==null||pinned!=null&&!pinned.equals(configuration))
                    throw new ResponseStatusException(HttpStatus.CONFLICT,"模型配置在创建重复批次期间发生变化，未保留任何草稿");
                pinned=configuration;
                jdbc.update("UPDATE acx_eval_batches SET dataset_id=?,dataset_fingerprint=?,dataset_split=?,dataset_offset=?,dataset_repeat=?,dataset_group_id=? WHERE id=?",id,dataset.fingerprint(),partition,request.offset(),repeat,groupId,batch);
                ids.add(batch);
            }
            int attempts=request.count()*request.repeats()*6;
            return new BatchResult(id,groupId,dataset.fingerprint(),partition,request.offset(),request.count(),request.repeats(),List.copyOf(ids),attempts,(long)attempts*request.maxOutputTokens());
        });
    }
    public record BudgetBatchRequest(UUID policyId,String modelId,String split,int offset,int count){}
    public record BudgetBatchResult(UUID batchId,UUID datasetId,UUID policyId,int count,int maxCallAttempts,long requestedOutputCap){}
    public BudgetBatchResult createBudgetBatch(UUID id,BudgetBatchRequest request){
        if(request==null||request.policyId()==null||request.offset()<0||request.offset()>99||request.count()<1||request.count()>10)
            throw bad("请选择候选版本，每批1至10题");
        EvaluationService.validateExactText(request.modelId(),200,"模型 ID");
        String partition=split(request.split());
        return transactions.execute(status->{
            if(jdbc.queryForList("SELECT id FROM acx_eval_datasets WHERE id=? FOR KEY SHARE",id).isEmpty())
                throw new ResponseStatusException(HttpStatus.NOT_FOUND,"测试集不存在");
            var snapshot=get(id);
            var policy=new cn.acx.cognitive.BudgetPolicyService(jdbc).get(request.policyId());
            var items=jdbc.query("SELECT question,expected FROM acx_eval_dataset_items WHERE dataset_id=? AND split=? ORDER BY item_no LIMIT ? OFFSET ?",
                (rs,n)->new EvaluationBatchService.Item(rs.getString(1),rs.getString(2)),id,partition,request.count(),request.offset());
            if(items.size()!=request.count())throw bad("所选范围超过分区题数");
            UUID batch=batches.create(new EvaluationBatchService.Create("预算专项 "+partition+" "+(request.offset()+1)+"+"+request.count(),request.modelId(),512,items));
            if(jdbc.queryForObject("SELECT config_fingerprint FROM acx_eval_batches WHERE id=?",String.class,batch)==null)
                throw new ResponseStatusException(HttpStatus.CONFLICT,"模型配置不可用");
            jdbc.update("UPDATE acx_eval_batches SET dataset_id=?,dataset_fingerprint=?,dataset_split=?,dataset_offset=?,budget_policy_id=? WHERE id=?",
                id,snapshot.fingerprint(),partition,request.offset(),policy.id(),batch);
            return new BudgetBatchResult(batch,id,policy.id(),items.size(),items.size()*2,outputCap(items,policy));
        });
    }
    private static long outputCap(List<EvaluationBatchService.Item> items,cn.acx.cognitive.BudgetPolicyService.Policy policy){
        long cap=0;
        for(var item:items){
            String level=cn.acx.cognitive.TaskComplexity.assess(item.question(),0,0,false).level();
            cap+=cn.acx.cognitive.BudgetPolicyService.baseline(level).tokens()+cn.acx.cognitive.BudgetPolicyService.allocation(policy,level).tokens();
        }
        return cap;
    }
    public record BudgetSweepRequest(List<UUID> policyIds,String modelId,int offset,int count,Integer repeats){
        public BudgetSweepRequest(List<UUID> policyIds,String modelId,int offset,int count){this(policyIds,modelId,offset,count,1);}
    }
    public record SweepCandidate(UUID policyId,String title,int batches,int maxCallAttempts,long requestedOutputCap){}
    public record BudgetSweepPreview(int repeats,int batches,int maxCallAttempts,long requestedOutputCap,List<SweepCandidate> candidates){}
    public record BudgetSweepResult(UUID groupId,List<BudgetBatchResult> batches,int maxCallAttempts,long requestedOutputCap){}
    private static int validateSweep(BudgetSweepRequest request){
        if(request==null||request.policyIds()==null||request.policyIds().size()<2||request.policyIds().size()>3||
            request.policyIds().stream().anyMatch(Objects::isNull)||new HashSet<>(request.policyIds()).size()!=request.policyIds().size()||
            request.offset()<0||request.offset()>99||request.count()<1||request.count()>10)
            throw bad("开发集寻优须选择2至3个不同候选版本，每批1至10题");
        EvaluationService.validateExactText(request.modelId(),200,"模型 ID");
        int repeats=request.repeats()==null?1:request.repeats();
        if(repeats<1||repeats>3)throw bad("每个候选重复次数须为1至3");
        return repeats;
    }
    /** Purely reads the immutable dataset and policies; no provider request or draft creation. */
    public BudgetSweepPreview previewBudgetSweep(UUID id,BudgetSweepRequest request){
        int repeats=validateSweep(request);
        return transactions.execute(status->{
            if(jdbc.queryForList("SELECT id FROM acx_eval_datasets WHERE id=? FOR KEY SHARE",id).isEmpty())
                throw new ResponseStatusException(HttpStatus.NOT_FOUND,"测试集不存在");
            var items=jdbc.query("SELECT question,expected FROM acx_eval_dataset_items WHERE dataset_id=? AND split='DEV' ORDER BY item_no LIMIT ? OFFSET ?",
                (rs,n)->new EvaluationBatchService.Item(rs.getString(1),rs.getString(2)),id,request.count(),request.offset());
            if(items.size()!=request.count())throw bad("所选范围超过开发集题数");
            var policies=new cn.acx.cognitive.BudgetPolicyService(jdbc);
            var candidates=new ArrayList<SweepCandidate>();
            for(var idPolicy:request.policyIds()){
                var policy=policies.get(idPolicy);
                candidates.add(new SweepCandidate(idPolicy,policy.title(),repeats,items.size()*2*repeats,outputCap(items,policy)*repeats));
            }
            return new BudgetSweepPreview(repeats,candidates.size()*repeats,
                candidates.stream().mapToInt(SweepCandidate::maxCallAttempts).sum(),
                candidates.stream().mapToLong(SweepCandidate::requestedOutputCap).sum(),List.copyOf(candidates));
        });
    }
    public BudgetSweepResult createBudgetSweep(UUID id,BudgetSweepRequest request){
        return transactions.execute(status->{
            var preview=previewBudgetSweep(id,request);
            var results=new ArrayList<BudgetBatchResult>();
            String fingerprint=null;
            int calls=0;long cap=0;
            for(var policy:request.policyIds())for(int repeat=1;repeat<=preview.repeats();repeat++){
                var result=createBudgetBatch(id,new BudgetBatchRequest(policy,request.modelId(),"DEV",request.offset(),request.count()));
                String actual=jdbc.queryForObject("SELECT config_fingerprint FROM acx_eval_batches WHERE id=?",String.class,result.batchId());
                if(actual==null||fingerprint!=null&&!fingerprint.equals(actual))throw new ResponseStatusException(HttpStatus.CONFLICT,"寻优批次配置变化，全部草稿回滚");
                fingerprint=actual;
                jdbc.update("UPDATE acx_eval_batches SET title=? WHERE id=?","预算寻优 DEV "+(request.offset()+1)+"+"+request.count()+" / "+policy.toString().substring(0,8)+" / R"+repeat,result.batchId());
                results.add(result);calls+=result.maxCallAttempts();cap+=result.requestedOutputCap();
            }
            if(calls!=preview.maxCallAttempts()||cap!=preview.requestedOutputCap())
                throw new ResponseStatusException(HttpStatus.CONFLICT,"实验预算已变化，全部草稿回滚");
            UUID group=UUID.randomUUID();
            jdbc.update("INSERT INTO acx_budget_sweep_groups(id,dataset_id,model_id,fingerprint,planned_batches,max_calls,output_cap) VALUES (?,?,?,?,?,?,?)",
                group,id,request.modelId(),fingerprint,results.size(),calls,cap);
            for(var result:results)jdbc.update("UPDATE acx_eval_batches SET budget_sweep_id=? WHERE id=?",group,result.batchId());
            return new BudgetSweepResult(group,List.copyOf(results),calls,cap);
        });
    }
    public record SweepGroup(UUID id,String modelId,String fingerprint,int planned,int draft,int ready,int running,int paused,int completed,int failed,int cancelled,int missing,int maxCallAttempts,long requestedOutputCap,String createdAt,String startedAt,List<UUID> batchIds){}
    public List<SweepGroup> sweepGroups(UUID datasetId){
        return jdbc.query("""
            WITH recent AS (SELECT * FROM acx_budget_sweep_groups WHERE dataset_id=? ORDER BY created_at DESC,id DESC LIMIT 30)
            SELECT g.id,g.model_id,g.fingerprint,g.planned_batches,
              count(b.id) FILTER(WHERE b.state='DRAFT')::int,
              count(b.id) FILTER(WHERE b.state='READY')::int,
              count(b.id) FILTER(WHERE b.state='RUNNING')::int,
              count(b.id) FILTER(WHERE b.state='PAUSED')::int,
              count(b.id) FILTER(WHERE b.state='COMPLETED')::int,
              count(b.id) FILTER(WHERE b.state='FAILED')::int,
              count(b.id) FILTER(WHERE b.state='CANCELLED')::int,
              (g.planned_batches-count(b.id))::int,g.max_calls,g.output_cap,g.created_at::text,g.started_at::text,
              string_agg(b.id::text,',' ORDER BY b.id)
            FROM recent g LEFT JOIN acx_eval_batches b ON b.budget_sweep_id=g.id AND b.dataset_id=g.dataset_id
            GROUP BY g.id,g.model_id,g.fingerprint,g.planned_batches,g.max_calls,g.output_cap,g.created_at,g.started_at
            ORDER BY g.created_at DESC,g.id DESC
            """,(rs,n)->new SweepGroup(rs.getObject(1,UUID.class),rs.getString(2),rs.getString(3),rs.getInt(4),rs.getInt(5),rs.getInt(6),rs.getInt(7),rs.getInt(8),rs.getInt(9),rs.getInt(10),rs.getInt(11),rs.getInt(12),rs.getInt(13),rs.getLong(14),rs.getString(15),rs.getString(16),rs.getString(17)==null?List.of():Arrays.stream(rs.getString(17).split(",")).map(UUID::fromString).toList()),datasetId);
    }
    public record SweepStart(List<UUID> batchIds,int expectedCalls,long expectedOutputCap,boolean confirmed){}
    public record SweepStarted(List<UUID> batchIds,int queued,int maxCallAttempts,long requestedOutputCap){}
    /** Atomically enqueue only pristine DEV budget drafts with an explicitly confirmed aggregate budget. */
    public SweepStarted startBudgetSweep(UUID datasetId,SweepStart request){
        if(request==null||!request.confirmed()||request.batchIds()==null||request.batchIds().size()<2||request.batchIds().size()>9||
            request.batchIds().stream().anyMatch(Objects::isNull)||new HashSet<>(request.batchIds()).size()!=request.batchIds().size()||
            request.expectedCalls()<4||request.expectedCalls()>180||request.expectedOutputCap()<1||request.expectedOutputCap()>368640)
            throw bad("请选择2至9个不同草稿并确认调用与输出预算");
        return transactions.execute(status->{
            var dataset=jdbc.queryForList("SELECT fingerprint FROM acx_eval_datasets WHERE id=? FOR KEY SHARE",datasetId);
            if(dataset.isEmpty())throw new ResponseStatusException(HttpStatus.NOT_FOUND,"测试集不存在");
            String datasetFingerprint=(String)dataset.getFirst().get("fingerprint");
            var ids=request.batchIds().stream().sorted().toList();
            String model=null,fingerprint=null;
            UUID groupId=null;boolean first=true;
            Integer offset=null,count=null;
            int calls=0;long cap=0;
            var policyCounts=new HashMap<UUID,Integer>();
            var policies=new cn.acx.cognitive.BudgetPolicyService(jdbc);
            for(UUID id:ids){
                var matches=jdbc.queryForList("SELECT * FROM acx_eval_batches WHERE id=? AND dataset_id=? FOR UPDATE",id,datasetId);
                if(matches.isEmpty())throw conflictSweep();
                var row=matches.getFirst();
                UUID policyId=(UUID)row.get("budget_policy_id"),actualGroup=(UUID)row.get("budget_sweep_id");
                if(!first&&!Objects.equals(groupId,actualGroup))throw conflictSweep();
                groupId=actualGroup;first=false;
                String actualModel=(String)row.get("model_id"),actualFingerprint=(String)row.get("config_fingerprint");
                Integer actualOffset=(Integer)row.get("dataset_offset");
                if(!"DRAFT".equals(row.get("state"))||!"DEV".equals(row.get("dataset_split"))||policyId==null||
                    actualModel==null||actualFingerprint==null||!actualFingerprint.matches("[0-9a-f]{64}")||
                    actualOffset==null||actualOffset<0||actualOffset>99||!datasetFingerprint.equals(row.get("dataset_fingerprint")))throw conflictSweep();
                if(model!=null&&(!model.equals(actualModel)||!fingerprint.equals(actualFingerprint)||!offset.equals(actualOffset)))throw conflictSweep();
                model=actualModel;fingerprint=actualFingerprint;offset=actualOffset;
                var stored=jdbc.queryForList("SELECT question,expected,state,run_id,budget_trial_id FROM acx_eval_batch_items WHERE batch_id=? ORDER BY item_no",id);
                if(stored.isEmpty()||stored.size()>10||count!=null&&count!=stored.size()||
                    stored.stream().anyMatch(r->!"PENDING".equals(r.get("state"))||r.get("run_id")!=null||r.get("budget_trial_id")!=null))throw conflictSweep();
                count=stored.size();
                var original=jdbc.query("SELECT question,expected FROM acx_eval_dataset_items WHERE dataset_id=? AND split='DEV' ORDER BY item_no LIMIT ? OFFSET ?",
                    (rs,n)->new EvaluationBatchService.Item(rs.getString(1),rs.getString(2)),datasetId,count,offset);
                var items=stored.stream().map(r->new EvaluationBatchService.Item((String)r.get("question"),(String)r.get("expected"))).toList();
                if(!items.equals(original))throw conflictSweep();
                calls+=count*2;cap+=outputCap(items,policies.get(policyId));
                policyCounts.merge(policyId,1,Integer::sum);
            }
            if(policyCounts.size()<2||policyCounts.size()>3||new HashSet<>(policyCounts.values()).size()!=1||
                policyCounts.values().stream().anyMatch(n->n<1||n>3)||calls!=request.expectedCalls()||cap!=request.expectedOutputCap())
                throw conflictSweep();
            if(groupId!=null){
                var groups=jdbc.queryForList("SELECT * FROM acx_budget_sweep_groups WHERE id=? AND dataset_id=? FOR UPDATE",groupId,datasetId);
                if(groups.isEmpty())throw conflictSweep();
                var group=groups.getFirst();
                if(group.get("started_at")!=null||!Objects.equals(group.get("model_id"),model)||!Objects.equals(group.get("fingerprint"),fingerprint)||
                    !Objects.equals(group.get("planned_batches"),ids.size())||!Objects.equals(group.get("max_calls"),calls)||
                    !Objects.equals(group.get("output_cap"),cap))throw conflictSweep();
            }
            batches.requireCurrentConfiguration(model,fingerprint);
            for(UUID id:ids)batches.start(id);
            if(groupId!=null)jdbc.update("UPDATE acx_budget_sweep_groups SET started_at=now() WHERE id=?",groupId);
            return new SweepStarted(List.copyOf(request.batchIds()),ids.size(),calls,cap);
        });
    }
    private static ResponseStatusException conflictSweep(){
        return new ResponseStatusException(HttpStatus.CONFLICT,"草稿状态、实验范围或预算不一致，整批未启动，请刷新核对");
    }
    public void delete(UUID id){
        transactions.executeWithoutResult(status->{
            if(jdbc.queryForList("SELECT id FROM acx_eval_datasets WHERE id=? FOR UPDATE",id).isEmpty())
                throw new ResponseStatusException(HttpStatus.NOT_FOUND,"测试集不存在");
            if(Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM acx_eval_batches WHERE dataset_id=?)",Boolean.class,id)))
                throw new ResponseStatusException(HttpStatus.CONFLICT,"测试集已关联实验批次，不能删除其来源快照");
            jdbc.update("DELETE FROM acx_eval_datasets WHERE id=?",id);
        });
    }
}
