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
        EvaluationService.validate(input.title(),120,"批次名称");
        EvaluationService.validate(input.modelId(),200,"模型 ID");
        int budget=input.maxOutputTokens()==null?512:input.maxOutputTokens();
        if(budget<32||budget>512)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"单次输出预算须为 32 至 512 Token");
        for(var item:input.items()){
            if(item==null)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"题目不能为空");
            EvaluationService.validate(item.question(),8000,"题目");
            EvaluationService.validate(item.expected(),2000,"标准答案");
        }
        String name=gateway.modelName(input.modelId());
        UUID id=UUID.randomUUID();
        transactions.executeWithoutResult(status->{
            jdbc.update("INSERT INTO acx_eval_batches(id,title,model_id,model_name,max_output_tokens,state) VALUES (?,?,?,?,?,'DRAFT')",
                id,input.title().strip(),input.modelId(),name,budget);
            int i=0;
            for(var item:input.items())jdbc.update("INSERT INTO acx_eval_batch_items(batch_id,item_no,question,expected,state) VALUES (?,?,?,?,'PENDING')",id,++i,item.question(),item.expected());
        });
        return id;
    }
    public List<Map<String,Object>> list(){
        return jdbc.queryForList("""
            SELECT b.*, (SELECT count(*) FROM acx_eval_batch_items i WHERE i.batch_id=b.id) AS item_count,
            (SELECT count(*) FROM acx_eval_batch_items i WHERE i.batch_id=b.id AND i.state='DONE') AS completed_count
            FROM acx_eval_batches b ORDER BY b.created_at DESC,b.id LIMIT 50
            """);
    }
    public Map<String,Object> detail(UUID id){
        var rows=jdbc.queryForList("SELECT * FROM acx_eval_batches WHERE id=?",id);
        if(rows.isEmpty())throw new ResponseStatusException(HttpStatus.NOT_FOUND,"评测批次不存在");
        return Map.of("batch",rows.getFirst(),"items",jdbc.queryForList("SELECT * FROM acx_eval_batch_items WHERE batch_id=? ORDER BY item_no",id));
    }
}
