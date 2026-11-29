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
    private void record(String id,String state,int status,long started){
        try{jdbc.update("INSERT INTO acx_tool_runs(id,tool_id,state,http_status,elapsed_ms) VALUES (?,?,?,?,?)",
            UUID.randomUUID(),id,state,status,(System.nanoTime()-started)/1_000_000);}
        catch(org.springframework.dao.DataAccessException e){
            org.slf4j.LoggerFactory.getLogger(ToolAuditService.class).warn("Tool audit unavailable: {}",e.getClass().getSimpleName());
        }
    }
    public List<Map<String,Object>> recent(){
        return jdbc.queryForList("SELECT id,tool_id,state,http_status,elapsed_ms,created_at FROM acx_tool_runs ORDER BY created_at DESC,id DESC LIMIT 100");
    }
}
