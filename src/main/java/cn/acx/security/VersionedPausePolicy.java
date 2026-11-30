package cn.acx.security;

import cn.acx.cognitive.OutputVerification;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Shared durable administrative pause policy with transactional audit events. */
public class VersionedPausePolicy {
    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    protected enum Scope {
        MCP("acx_mcp_runtime_policy","acx_mcp_runtime_events","远程工具执行已被管理员暂停"),
        TASK("acx_task_dispatch_policy","acx_task_dispatch_events","任务调度已暂停"),
        EVALUATION("acx_eval_dispatch_policy","acx_eval_dispatch_events","评测调度已暂停");
        final String policy,events,lockedMessage;
        Scope(String policy,String events,String lockedMessage){this.policy=policy;this.events=events;this.lockedMessage=lockedMessage;}
    }
    private final Scope scope;
    protected VersionedPausePolicy(JdbcTemplate jdbc,TransactionTemplate tx,Scope scope){this.jdbc=jdbc;this.tx=tx;this.scope=scope;}
    public record State(boolean paused,long revision){}
    public record Change(boolean paused,long expectedRevision,boolean confirmed,String note){}
    public record Event(long revision,boolean paused,String note,String createdAt){}
    /** Must be called inside the claim transaction. A shared lock serializes claims with pause changes. */
    protected static boolean canClaim(JdbcTemplate jdbc,Scope scope){
        return Boolean.FALSE.equals(jdbc.queryForObject("SELECT paused FROM "+scope.policy+" WHERE singleton=1 FOR SHARE",Boolean.class));
    }
    public State state(){
        try{return jdbc.queryForObject("SELECT paused,revision FROM "+scope.policy+" WHERE singleton=1",
            (rs,n)->new State(rs.getBoolean(1),rs.getLong(2)));}
        catch(org.springframework.dao.DataAccessException e){throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"无法读取执行安全策略，执行已拒绝");}
    }
    public void requireOpen(){
        if(state().paused())throw new ResponseStatusException(HttpStatus.LOCKED,scope.lockedMessage);
    }
    public State change(Change change){
        if(change==null||!change.confirmed()||change.expectedRevision()<1||change.note()==null||change.note().isBlank()||change.note().length()>200||OutputVerification.hasInvalidEncoding(change.note()))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"请确认操作并填写1至200字符的变更原因");
        return tx.execute(status->{
            State current=jdbc.queryForObject("SELECT paused,revision FROM "+scope.policy+" WHERE singleton=1 FOR UPDATE",
                (rs,n)->new State(rs.getBoolean(1),rs.getLong(2)));
            if(current.revision()!=change.expectedRevision())
                throw new ResponseStatusException(HttpStatus.CONFLICT,"执行策略版本已变化，请刷新后重试");
            if(current.paused()==change.paused())return current;
            long next=Math.addExact(current.revision(),1);
            jdbc.update("UPDATE "+scope.policy+" SET paused=?,revision=? WHERE singleton=1",change.paused(),next);
            jdbc.update("INSERT INTO "+scope.events+"(revision,paused,note) VALUES (?,?,?)",next,change.paused(),change.note().strip());
            return new State(change.paused(),next);
        });
    }
    public List<Event> history(){
        return jdbc.query("SELECT revision,paused,note,created_at::text FROM "+scope.events+" ORDER BY revision DESC LIMIT 50",
            (rs,n)->new Event(rs.getLong(1),rs.getBoolean(2),rs.getString(3),rs.getString(4)));
    }
}
