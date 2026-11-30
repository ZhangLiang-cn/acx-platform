package cn.acx.evaluation;

import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import cn.acx.evaluation.ModelEvaluationEvidence.Sample;

/** Read-only, provenance-checked evidence. Repeated questions are not independent samples. */
@Service
public class DatasetRepeatEvidence {
    private final JdbcTemplate jdbc;
    public DatasetRepeatEvidence(JdbcTemplate jdbc){this.jdbc=jdbc;}
    public record Group(UUID id,String modelId,String modelName,String split,int offset,int budget,int batches,String createdAt){}
    public record Repeat(int repeat,UUID batchId,String state,int planned,int linked,PairedEvaluationEvidence.Summary paired){}
    public record Report(UUID groupId,String datasetFingerprint,List<Repeat> repeats,PairedEvaluationEvidence.Summary pooled,
                         int distinctPlannedQuestions,int fullyObservedQuestions,Double questionMeanDelta,String status){}
    public List<Group> groups(UUID datasetId){
        return jdbc.query("""
            SELECT dataset_group_id,model_id,model_name,dataset_split,dataset_offset,max_output_tokens,
              count(*)::integer,min(created_at)::text
            FROM acx_eval_batches WHERE dataset_id=? AND dataset_group_id IS NOT NULL
            GROUP BY dataset_group_id,model_id,model_name,dataset_split,dataset_offset,max_output_tokens
            ORDER BY min(created_at) DESC,dataset_group_id LIMIT 50
            """,(rs,n)->new Group(rs.getObject(1,UUID.class),rs.getString(2),rs.getString(3),rs.getString(4),rs.getInt(5),rs.getInt(6),rs.getInt(7),rs.getString(8)),datasetId);
    }
    record Row(UUID batchId,int repeat,String state,String fingerprint,int itemNo,boolean linked,String mode,Sample sample){}
    public Report report(UUID datasetId,UUID groupId){
        // The entire evidence is read in one statement, so concurrent batch commits cannot split the snapshot.
        var rows=jdbc.query("""
            SELECT b.id,b.dataset_repeat,b.state,b.dataset_fingerprint,i.item_no,r.id IS NOT NULL,
              e.mode,e.outcome,e.passed,e.calls,e.error_code,e.tokens,e.latency_ms
            FROM acx_eval_batches b JOIN acx_eval_datasets d ON d.id=b.dataset_id
            JOIN acx_eval_batch_items i ON i.batch_id=b.id
            LEFT JOIN LATERAL (
                SELECT question,expected FROM acx_eval_dataset_items
                WHERE dataset_id=b.dataset_id AND split=b.dataset_split
                ORDER BY item_no LIMIT 1 OFFSET (b.dataset_offset+i.item_no-1)
            ) original ON true
            LEFT JOIN acx_eval_runs r ON r.id=i.run_id
              AND r.model_id=b.model_id AND r.model_name=b.model_name
              AND r.config_fingerprint=b.config_fingerprint AND r.max_output_tokens=b.max_output_tokens
              AND r.protocol_version=? AND r.question=i.question AND r.expected=i.expected
              AND b.dataset_fingerprint=d.fingerprint AND original.question=i.question AND original.expected=i.expected
              AND i.state='DONE' AND i.error IS NULL
              AND NOT EXISTS (SELECT 1 FROM acx_eval_batch_items duplicate JOIN acx_eval_batches other ON other.id=duplicate.batch_id
                WHERE other.dataset_group_id=b.dataset_group_id AND duplicate.run_id=i.run_id
                  AND (duplicate.batch_id<>i.batch_id OR duplicate.item_no<>i.item_no))
            LEFT JOIN acx_eval_results e ON e.run_id=r.id AND e.mode IN ('ACX','RETRY_CONTROL')
            WHERE b.dataset_id=? AND b.dataset_group_id=?
            ORDER BY b.dataset_repeat,i.item_no,e.mode
            """,(rs,n)->new Row(rs.getObject(1,UUID.class),rs.getInt(2),rs.getString(3),rs.getString(4),rs.getInt(5),rs.getBoolean(6),rs.getString(7),
                new Sample(rs.getString(8),rs.getBoolean(9),rs.getInt(10),rs.getString(11),rs.getObject(12,Long.class),rs.getLong(13))),EvaluationService.PROTOCOL_VERSION,datasetId,groupId);
        if(rows.isEmpty())throw new ResponseStatusException(HttpStatus.NOT_FOUND,"实验组不存在");
        return aggregate(groupId,rows);
    }
    static Report aggregate(UUID id,List<Row> rows){
        record Key(UUID batchId,int itemNo){}
        var samples=new LinkedHashMap<Key,Map<String,Sample>>();
        var headers=new LinkedHashMap<UUID,Row>();
        var linked=new HashSet<Key>();
        for(var r:rows){
            headers.putIfAbsent(r.batchId(),r);
            var key=new Key(r.batchId(),r.itemNo());
            var item=samples.computeIfAbsent(key,k->new HashMap<>());
            if(r.linked()){linked.add(key);if(r.mode()!=null)item.put(r.mode(),r.sample());}
        }
        var repeats=new ArrayList<Repeat>();
        var byQuestion=new TreeMap<Integer,List<Map<String,Sample>>>();
        for(var entry:headers.entrySet()){
            var batch=entry.getKey();var h=entry.getValue();
            var batchSamples=samples.entrySet().stream().filter(e->e.getKey().batchId().equals(batch)).toList();
            for(var s:batchSamples)byQuestion.computeIfAbsent(s.getKey().itemNo(),k->new ArrayList<>()).add(s.getValue());
            repeats.add(new Repeat(h.repeat(),batch,h.state(),batchSamples.size(),(int)linked.stream().filter(k->k.batchId().equals(batch)).count(),
                PairedEvaluationEvidence.summarize(batchSamples.stream().map(Map.Entry::getValue).toList())));
        }
        int fully=0;double mean=0;
        for(var observations:byQuestion.values()){
            var summary=PairedEvaluationEvidence.summarize(observations);
            if(summary.validPairs()!=repeats.size())continue;
            fully++;mean+=summary.accuracyDelta();
        }
        var pooled=PairedEvaluationEvidence.summarize(samples.values());
        boolean complete=repeats.stream().allMatch(r->"COMPLETED".equals(r.state()))&&pooled.validPairs()==pooled.runs()&&fully==byQuestion.size();
        return new Report(id,rows.getFirst().fingerprint(),List.copyOf(repeats),pooled,byQuestion.size(),fully,fully==0?null:mean/fully,complete?"COMPLETE":"PARTIAL");
    }
}
