package cn.acx.mcp;

import cn.acx.cognitive.OutputVerification;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Administrative suspension of remote tool calls, independent of the static allowlist. */
@Service
public class McpRuntimeGate {
    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    public McpRuntimeGate(JdbcTemplate jdbc,TransactionTemplate tx){this.jdbc=jdbc;this.tx=tx;}
    public record State(boolean paused,long revision){}
    public record Change(boolean paused,long expectedRevision,boolean confirmed,String note){}
    public record Event(long revision,boolean paused,String note,String createdAt){}
    public State state(){
        try{return jdbc.queryForObject("SELECT paused,revision FROM acx_mcp_runtime_policy WHERE singleton=1",
            (rs,n)->new State(rs.getBoolean(1),rs.getLong(2)));}
        catch(org.springframework.dao.DataAccessException e){throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"无法读取执行安全策略，远程执行已拒绝");}
    }
    public void requireOpen(){
        if(state().paused())throw new ResponseStatusException(HttpStatus.LOCKED,"远程工具执行已被管理员暂停");
    }
    public State change(Change change){
        if(change==null||!change.confirmed()||change.expectedRevision()<1||change.note()==null||change.note().isBlank()||change.note().length()>200||OutputVerification.hasInvalidEncoding(change.note()))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"请确认操作并填写1至200字符的变更原因");
        return tx.execute(status->{
            State current=jdbc.queryForObject("SELECT paused,revision FROM acx_mcp_runtime_policy WHERE singleton=1 FOR UPDATE",
                (rs,n)->new State(rs.getBoolean(1),rs.getLong(2)));
            if(current.revision()!=change.expectedRevision())
                throw new ResponseStatusException(HttpStatus.CONFLICT,"执行策略版本已变化，请刷新后重试");
            if(current.paused()==change.paused())return current;
            long next=Math.addExact(current.revision(),1);
            jdbc.update("UPDATE acx_mcp_runtime_policy SET paused=?,revision=? WHERE singleton=1",change.paused(),next);
            jdbc.update("INSERT INTO acx_mcp_runtime_events(revision,paused,note) VALUES (?,?,?)",next,change.paused(),change.note().strip());
            return new State(change.paused(),next);
        });
    }
    public List<Event> history(){
        return jdbc.query("SELECT revision,paused,note,created_at::text FROM acx_mcp_runtime_events ORDER BY revision DESC LIMIT 50",
            (rs,n)->new Event(rs.getLong(1),rs.getBoolean(2),rs.getString(3),rs.getString(4)));
    }
}
