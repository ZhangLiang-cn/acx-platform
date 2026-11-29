package cn.acx.evaluation;

import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

/** Immutable, protocol-separated reports; only server-generated results can be persisted. */
public final class EqualBudgetArchive {
    private final JdbcTemplate jdbc;
    private final JsonMapper json=JsonMapper.builder().build();
    public EqualBudgetArchive(JdbcTemplate jdbc){this.jdbc=jdbc;}
    public record Stored(UUID id,String createdAt,String question,String expected,EqualBudgetExperiment.Report report){}
    public record Summary(UUID id,String createdAt,String modelId,String protocol,String status,int perPathOutputCap,Integer attemptedCalls){}
    public Stored save(EqualBudgetExperiment.Request request,EqualBudgetExperiment.Report report){
        UUID id=UUID.randomUUID();
        String created=jdbc.queryForObject("""
            INSERT INTO acx_equal_budget_runs(id,model_id,question,expected,report)
            VALUES (?,?,?,?,CAST(? AS jsonb)) RETURNING created_at::text
            """,String.class,id,request.modelId(),request.question(),request.expected(),json.writeValueAsString(report));
        return new Stored(id,created,request.question(),request.expected(),report);
    }
    public List<Summary> list(int page){
        if(page<0||page>200)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"历史页码须为0至200");
        return jdbc.query("""
            SELECT id,created_at::text,model_id,report->>'protocol',report->>'status',
                (report->>'perPathOutputCap')::integer,(report->>'attemptedCalls')::integer
            FROM acx_equal_budget_runs ORDER BY created_at DESC,id DESC LIMIT 50 OFFSET ?
            """,(rs,n)->new Summary(rs.getObject(1,UUID.class),rs.getString(2),rs.getString(3),rs.getString(4),rs.getString(5),rs.getInt(6),rs.getObject(7,Integer.class)),page*50);
    }
    public Stored get(UUID id){
        return jdbc.query("SELECT id,created_at::text,question,expected,report::text FROM acx_equal_budget_runs WHERE id=?",
            (rs,n)->new Stored(rs.getObject(1,UUID.class),rs.getString(2),rs.getString(3),rs.getString(4),
                json.readValue(rs.getString(5),EqualBudgetExperiment.Report.class)),id)
            .stream().findFirst().orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"实验记录不存在"));
    }
    public void delete(UUID id){
        if(jdbc.update("DELETE FROM acx_equal_budget_runs WHERE id=?",id)==0)
            throw new ResponseStatusException(HttpStatus.NOT_FOUND,"实验记录不存在");
    }
}
