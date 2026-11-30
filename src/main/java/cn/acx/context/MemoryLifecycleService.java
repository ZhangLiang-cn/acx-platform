package cn.acx.context;

import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Independent lifecycle revision: content restoration does not reactivate memory. */
@Service
public class MemoryLifecycleService {
    private final JdbcTemplate jdbc;
    public MemoryLifecycleService(JdbcTemplate jdbc){this.jdbc=jdbc;}
    public record State(UUID id,boolean enabled,String expiresAt,int revision,String status){}
    public record Update(Boolean enabled,Integer ttlDays,int expectedRevision){}
    public State get(UUID id){
        return jdbc.query("""
            SELECT id,memory_enabled,memory_expires_at,lifecycle_revision,
                CASE WHEN NOT memory_enabled THEN 'DISABLED'
                     WHEN memory_expires_at<=statement_timestamp() THEN 'EXPIRED'
                     ELSE 'ACTIVE' END
            FROM acx_context_items WHERE id=? AND kind='MEMORY'
            """,(rs,n)->new State(rs.getObject(1,UUID.class),rs.getBoolean(2),
                rs.getString(3),rs.getInt(4),rs.getString(5)),id)
            .stream().findFirst().orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"长期记忆不存在"));
    }
    @Transactional
    public State update(UUID id,Update input){
        if(input==null||input.enabled()==null||input.expectedRevision()<1||input.expectedRevision()==Integer.MAX_VALUE||
            (input.ttlDays()!=null&&(input.ttlDays()<0||input.ttlDays()>3650)))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"生命周期参数不合法：有效期为0至3650天，空值保留原期限");
        int changed=jdbc.update("""
            UPDATE acx_context_items
            SET memory_enabled=?,memory_expires_at=CASE
                WHEN CAST(? AS integer) IS NULL THEN memory_expires_at
                WHEN CAST(? AS integer)=0 THEN NULL
                ELSE statement_timestamp()+CAST(? AS integer)*interval '1 day' END,
                lifecycle_revision=lifecycle_revision+1
            WHERE id=? AND kind='MEMORY' AND lifecycle_revision=?
            """,input.enabled(),input.ttlDays(),input.ttlDays(),input.ttlDays(),id,input.expectedRevision());
        if(changed==0){get(id);throw new ResponseStatusException(HttpStatus.CONFLICT,"记忆生命周期已改变，请重新读取");}
        return get(id);
    }
}
