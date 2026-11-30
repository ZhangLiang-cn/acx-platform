package cn.acx.cognitive;

import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Explicit experimental policy selection. No automatic promotion from unrelated evaluation evidence. */
@Service
public class BudgetPolicyService {
    private final JdbcTemplate jdbc;
    public BudgetPolicyService(JdbcTemplate jdbc){this.jdbc=jdbc;}
    public record Policy(UUID id,String title,int low,int medium,int high,String createdAt){}
    public record Create(String title,int low,int medium,int high){}
    public record Selection(UUID activeId,int revision,Policy policy){}
    public record Switch(UUID targetId,int expectedRevision,boolean experimentalConsent,String note){}
    public record Event(int revision,UUID previousId,UUID activeId,String note,String createdAt){}
    public record Allocation(int tokens,String strategy){}
    public static Allocation baseline(String level){return new Allocation(switch(level){case "LOW"->512;case "HIGH"->2048;default->1024;},"COMPLEXITY_RULES_V1");}
    private static ResponseStatusException bad(String note){return new ResponseStatusException(HttpStatus.BAD_REQUEST,note);}
    private static void validText(String text,int limit){
        if(text==null||text.isBlank()||text.length()>limit||OutputVerification.hasInvalidEncoding(text)||!OutputVerification.hasVisibleOutput(text))throw bad("文本不合法");
    }
    private static Policy row(java.sql.ResultSet rs,int n)throws java.sql.SQLException{
        return new Policy(rs.getObject(1,UUID.class),rs.getString(2),rs.getInt(3),rs.getInt(4),rs.getInt(5),rs.getString(6));
    }
    public List<Policy> list(){return jdbc.query("SELECT id,title,low_tokens,medium_tokens,high_tokens,created_at::text FROM acx_budget_policies ORDER BY created_at DESC,id DESC LIMIT 100",BudgetPolicyService::row);}
    public Policy get(UUID id){return jdbc.query("SELECT id,title,low_tokens,medium_tokens,high_tokens,created_at::text FROM acx_budget_policies WHERE id=?",BudgetPolicyService::row,id).stream().findFirst().orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"预算策略不存在"));}
    @Transactional public Policy create(Create input){
        if(input==null||input.low()<32||input.high()>2048||input.low()>input.medium()||input.medium()>input.high())throw bad("预算须满足 32 ≤ 低 ≤ 中 ≤ 高 ≤ 2048");
        validText(input.title(),120);
        jdbc.execute("LOCK TABLE acx_budget_policies IN SHARE ROW EXCLUSIVE MODE");
        if(jdbc.queryForObject("SELECT count(*) FROM acx_budget_policies",Long.class)>=100)throw new ResponseStatusException(HttpStatus.CONFLICT,"策略版本已达100个");
        UUID id=UUID.randomUUID();
        jdbc.update("INSERT INTO acx_budget_policies(id,title,low_tokens,medium_tokens,high_tokens) VALUES (?,?,?,?,?)",id,input.title().strip(),input.low(),input.medium(),input.high());
        return get(id);
    }
    public Selection current(){
        return jdbc.queryForObject("""
            SELECT s.active_id,s.revision,p.id,p.title,p.low_tokens,p.medium_tokens,p.high_tokens,p.created_at::text
            FROM acx_budget_policy_state s LEFT JOIN acx_budget_policies p ON p.id=s.active_id WHERE s.singleton=1
            """,(rs,n)->new Selection(rs.getObject(1,UUID.class),rs.getInt(2),rs.getObject(3,UUID.class)==null?null:
                new Policy(rs.getObject(3,UUID.class),rs.getString(4),rs.getInt(5),rs.getInt(6),rs.getInt(7),rs.getString(8))));
    }
    public Allocation allocate(String level){
        return allocation(current().policy(),level);
    }
    public static Allocation allocation(Policy p,String level){
        if(p==null)return baseline(level);
        return new Allocation(switch(level){case "LOW"->p.low();case "HIGH"->p.high();default->p.medium();},"EXPERIMENTAL_BUDGET:"+p.id());
    }
    @Transactional public Selection activate(Switch input){
        if(input==null||input.expectedRevision()<1||input.expectedRevision()==Integer.MAX_VALUE)throw bad("状态版本不合法");
        validText(input.note(),500);
        if(input.targetId()!=null&&!input.experimentalConsent())throw bad("实验策略需要明确授权，尚未证明收益");
        jdbc.queryForObject("SELECT revision FROM acx_budget_policy_state WHERE singleton=1 FOR UPDATE",Integer.class);
        var previous=current();
        if(previous.revision()!=input.expectedRevision())throw new ResponseStatusException(HttpStatus.CONFLICT,"策略状态已改变，请重新读取");
        if(Objects.equals(previous.activeId(),input.targetId()))return previous;
        if(input.targetId()!=null)get(input.targetId());
        int next=previous.revision()+1;
        jdbc.update("UPDATE acx_budget_policy_state SET active_id=?,revision=? WHERE singleton=1",input.targetId(),next);
        jdbc.update("INSERT INTO acx_budget_policy_events(revision,previous_id,active_id,note) VALUES (?,?,?,?)",next,previous.activeId(),input.targetId(),input.note().strip());
        return current();
    }
    public List<Event> history(){return jdbc.query("SELECT revision,previous_id,active_id,note,created_at::text FROM acx_budget_policy_events ORDER BY revision DESC LIMIT 50",
        (rs,n)->new Event(rs.getInt(1),rs.getObject(2,UUID.class),rs.getObject(3,UUID.class),rs.getString(4),rs.getString(5)));}
}
