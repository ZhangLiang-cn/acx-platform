package cn.acx.model;

import java.time.Instant;
import java.time.Duration;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

@Service
public class ModelHealthService {
    public record Profile(String modelId,String modelName,String type,String state,Long latencyMs,Instant testedAt,String error) {}
    private final ModelGateway gateway;
    private final JdbcTemplate jdbc;
    public ModelHealthService(ModelGateway gateway,JdbcTemplate jdbc){this.gateway=gateway;this.jdbc=jdbc;}
    public List<Profile> profiles(){
        var saved=jdbc.query("SELECT model_id,model_name,state,latency_ms,tested_at,error FROM acx_model_probes",
            (rs,n)->new Profile(rs.getString(1),rs.getString(2),"",rs.getString(3),rs.getObject(4,Long.class),rs.getTimestamp(5).toInstant(),rs.getString(6)));
        var result=new ArrayList<Profile>();
        for(var m:gateway.list()){
            var row=saved.stream().filter(p->p.modelId().equals(m.id())&&p.modelName().equals(m.name())).findFirst();
            if(row.isEmpty())result.add(new Profile(m.id(),m.name(),m.type(),"UNTESTED",null,null,null));
            else{
                var p=row.get();
                String state=p.testedAt().isBefore(Instant.now().minus(Duration.ofHours(24)))?"STALE":p.state();
                result.add(new Profile(m.id(),m.name(),m.type(),state,p.latencyMs(),p.testedAt(),p.error()));
            }
        }
        return result;
    }
    public Map<String,Object> probe(String id){
        final String name; final Object identity;
        synchronized(gateway){name=gateway.modelName(id);identity=gateway.configurationIdentity(id);}
        try{
            var answer=gateway.generate(id,List.of(ModelGateway.message("user","Reply with OK.")),32);
            synchronized(gateway){
                if(identity!=gateway.configurationIdentity(id))throw new ResponseStatusException(HttpStatus.CONFLICT,"模型配置已变更，本次测试结果已作废，请重新实测");
                persist(id,name,"RESPONDED",answer.latencyMs(),null);
            }
            return Map.of("state","RESPONDED","latencyMs",answer.latencyMs(),"content",answer.content());
        }catch(ResponseStatusException e){
            // Local concurrency limits do not establish provider failure.
            synchronized(gateway){
                if(identity!=gateway.configurationIdentity(id))throw new ResponseStatusException(HttpStatus.CONFLICT,"模型配置已变更，本次测试结果已作废，请重新实测");
                if(e.getStatusCode().value()!=429)persist(id,name,"FAILED",null,e.getReason());
            }
            throw e;
        }
    }
    private void persist(String id,String name,String state,Long latency,String error){
        jdbc.update("""
            INSERT INTO acx_model_probes(model_id,model_name,state,latency_ms,tested_at,error)
            VALUES (?,?,?,?,now(),?)
            ON CONFLICT(model_id) DO UPDATE SET model_name=excluded.model_name,state=excluded.state,
              latency_ms=excluded.latency_ms,tested_at=excluded.tested_at,error=excluded.error
            """,id,name,state,latency,error);
    }
    public Profile select(){
        return select(profiles()).orElseThrow(()->new ResponseStatusException(HttpStatus.CONFLICT,"自动路由需要至少一个 24 小时内实测响应成功的模型"));
    }
    static Optional<Profile> select(List<Profile> profiles){
        return profiles.stream().filter(p->"RESPONDED".equals(p.state())&&p.latencyMs()!=null&&p.testedAt()!=null&&
            !p.testedAt().isBefore(Instant.now().minus(Duration.ofHours(24))))
            .min(Comparator.<Profile>comparingInt(p->"LOCAL".equals(p.type())?0:1)
                .thenComparingLong(Profile::latencyMs).thenComparing(Profile::modelId));
    }
}
