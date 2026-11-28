package cn.acx.model;

import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

@Service
public class ModelCapabilityService {
    public record Input(String tier,String notes){}
    public record Profile(String modelId,String modelName,String tier,String notes,String updatedAt){}
    private final JdbcTemplate jdbc;
    private final ModelGateway gateway;
    public ModelCapabilityService(JdbcTemplate jdbc,ModelGateway gateway){this.jdbc=jdbc;this.gateway=gateway;}
    public List<Profile> list(){
        synchronized(gateway){
            var names=new HashMap<String,String>();
            gateway.list().forEach(m->names.put(m.id(),m.name()));
            return jdbc.query("SELECT model_id,model_name,tier,notes,updated_at FROM acx_model_capabilities ORDER BY model_id",
                (rs,i)->new Profile(rs.getString(1),rs.getString(2),rs.getString(3),rs.getString(4),rs.getString(5)))
                .stream().filter(p->Objects.equals(names.get(p.modelId()),p.modelName())).toList();
        }
    }
    public Profile save(String id,Input input){
        if(input==null||input.tier()==null||!Set.of("LIGHT","STANDARD","ADVANCED").contains(input.tier())||input.notes()==null||input.notes().length()>500)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"能力等级无效或备注超过 500 字符");
        synchronized(gateway){
            String name=gateway.modelName(id);
            jdbc.update("""
                INSERT INTO acx_model_capabilities(model_id,model_name,tier,notes)
                VALUES (?,?,?,?) ON CONFLICT(model_id) DO UPDATE SET model_name=excluded.model_name,
                tier=excluded.tier,notes=excluded.notes,updated_at=now()
                """,id,name,input.tier(),input.notes().strip());
            return list().stream().filter(p->p.modelId().equals(id)).findFirst().orElseThrow();
        }
    }
    public void delete(String id){
        synchronized(gateway){gateway.modelName(id);jdbc.update("DELETE FROM acx_model_capabilities WHERE model_id=?",id);}
    }
}
