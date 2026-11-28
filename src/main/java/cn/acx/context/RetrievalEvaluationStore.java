package cn.acx.context;

import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.ObjectMapper;

@Repository
public class RetrievalEvaluationStore {
    private final JdbcTemplate jdbc;
    private final ObjectMapper json;
    public RetrievalEvaluationStore(JdbcTemplate jdbc,ObjectMapper json){this.jdbc=jdbc;this.json=json;}
    public UUID save(RetrievalEvaluationService.Request request,RetrievalEvaluationService.Result result){
        UUID id=UUID.randomUUID();
        jdbc.update("INSERT INTO acx_retrieval_evaluations(id,query_text,knowledge,memory,compare_hybrid,relevance_labels,result_json) VALUES (?,?,?,?,?,CAST(? AS jsonb),CAST(? AS jsonb))",
            id,request.query(),request.knowledge(),request.memory(),request.compareHybrid(),json.writeValueAsString(request.relevant()),json.writeValueAsString(result));
        return id;
    }
    public List<Map<String,Object>> list(int limit,int offset){
        if(limit<1||limit>50||offset<0||offset>100000)throw new IllegalArgumentException("Invalid history page");
        return jdbc.queryForList("SELECT id, LEFT(query_text,240) AS query_preview, knowledge,memory,compare_hybrid,created_at FROM acx_retrieval_evaluations ORDER BY created_at DESC,id DESC LIMIT ? OFFSET ?",limit,offset);
    }
    public Optional<Map<String,Object>> detail(UUID id){
        return jdbc.query("SELECT id,query_text,knowledge,memory,compare_hybrid,relevance_labels::text AS relevance_labels,result_json::text AS result_json,created_at FROM acx_retrieval_evaluations WHERE id=?", (rs,n)->{
            Map<String,Object> row=new LinkedHashMap<>();
            row.put("id",rs.getObject("id"));row.put("query",rs.getString("query_text"));
            row.put("knowledge",rs.getBoolean("knowledge"));row.put("memory",rs.getBoolean("memory"));row.put("compareHybrid",rs.getBoolean("compare_hybrid"));
            row.put("relevant",json.readTree(rs.getString("relevance_labels")));row.put("result",json.readTree(rs.getString("result_json")));row.put("createdAt",rs.getTimestamp("created_at").toInstant().toString());
            return row;
        },id).stream().findFirst();
    }
    public boolean delete(UUID id){return jdbc.update("DELETE FROM acx_retrieval_evaluations WHERE id=?",id)==1;}
}
