package cn.acx.tool;

import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class ToolAuditService {
    private final JdbcTemplate jdbc;
    private final LocalToolRegistry registry;
    public ToolAuditService(JdbcTemplate jdbc,LocalToolRegistry registry){this.jdbc=jdbc;this.registry=registry;}
    public LocalToolRegistry.Execution execute(String id,Map<String,String> args){
        boolean known=registry.list().stream().anyMatch(t->t.id().equals(id));
        if(!known)return registry.execute(id,args);
        long started=System.nanoTime();
        LocalToolRegistry.Execution result;
        try{result=registry.execute(id,args);}
        catch(ResponseStatusException e){record(id,"FAILED",e.getStatusCode().value(),started);throw e;}
        catch(RuntimeException e){record(id,"FAILED",500,started);throw e;}
        record(id,"COMPLETED",200,started);
        return result;
    }
    public cn.acx.mcp.McpProtocol.ToolResult executeRemote(String name,java.util.function.Supplier<cn.acx.mcp.McpProtocol.ToolResult> action){
        // Use a bounded hash identifier for names longer than the audit column permits.
        if(name==null||!name.matches("[A-Za-z0-9_.-]{1,256}"))
            throw new ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST,"无效远程工具名称");
        String id="mcp:"+name;
        if(id.length()>64){
            try{id="mcp:"+java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(name.getBytes(java.nio.charset.StandardCharsets.UTF_8))).substring(0,60);}
            catch(java.security.NoSuchAlgorithmException e){throw new IllegalStateException(e);}
        }
        long started=System.nanoTime();
        cn.acx.mcp.McpProtocol.ToolResult result;
        try{result=action.get();}
        catch(ResponseStatusException e){record(id,"FAILED",e.getStatusCode().value(),started);throw e;}
        catch(RuntimeException e){record(id,"FAILED",500,started);throw e;}
        record(id,result.error()?"FAILED":"COMPLETED",200,started);
        return result;
    }
    private void record(String id,String state,int status,long started){
        try{jdbc.update("INSERT INTO acx_tool_runs(id,tool_id,state,http_status,elapsed_ms) VALUES (?,?,?,?,?)",
            UUID.randomUUID(),id,state,status,(System.nanoTime()-started)/1_000_000);}
        catch(org.springframework.dao.DataAccessException e){
            org.slf4j.LoggerFactory.getLogger(ToolAuditService.class).warn("Tool audit unavailable: {}",e.getClass().getSimpleName());
        }
    }
    public record AuditBucket(String kind,long total,long completed,long failed,Long p95Ms){}
    public record AuditSummary(int hours,String asOf,List<AuditBucket> buckets){}
    public AuditSummary summary(int hours){
        if(hours!=24&&hours!=168)throw new ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST,"仅支持最近24小时或7天");
        // One snapshot; bounded result cardinality, including both empty groups.
        String asOf=java.time.Instant.now().toString();
        var buckets=jdbc.query("""
            WITH kinds(kind) AS (VALUES ('LOCAL'),('MCP')),
            totals AS (
                SELECT CASE WHEN tool_id LIKE 'mcp:%' THEN 'MCP' ELSE 'LOCAL' END AS kind,
                    count(*) AS total,
                    count(*) FILTER (WHERE state='COMPLETED') AS completed,
                    count(*) FILTER (WHERE state='FAILED') AS failed,
                    round(percentile_cont(0.95) WITHIN GROUP (ORDER BY elapsed_ms))::bigint AS p95_ms
                FROM acx_tool_runs
                WHERE created_at >= CAST(? AS timestamptz) - (? * interval '1 hour')
                  AND created_at <= CAST(? AS timestamptz)
                GROUP BY 1
            )
            SELECT k.kind,coalesce(t.total,0),coalesce(t.completed,0),coalesce(t.failed,0),t.p95_ms
            FROM kinds k LEFT JOIN totals t ON t.kind=k.kind ORDER BY k.kind
            """,(rs,n)->new AuditBucket(rs.getString(1),rs.getLong(2),rs.getLong(3),rs.getLong(4),rs.getObject(5,Long.class)),asOf,hours,asOf);
        return new AuditSummary(hours,asOf,List.copyOf(buckets));
    }
    public List<Map<String,Object>> recent(){
        return jdbc.queryForList("SELECT id,tool_id,state,http_status,elapsed_ms,created_at FROM acx_tool_runs ORDER BY created_at DESC,id DESC LIMIT 100");
    }
}
