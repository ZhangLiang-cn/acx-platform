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
        var byId=new HashMap<String,Profile>();
        for(var p:saved)byId.put(p.modelId(),p);
        var result=new ArrayList<Profile>();
        Instant now=Instant.now();
        for(var m:gateway.list()){
            var row=Optional.ofNullable(byId.get(m.id())).filter(p->p.modelName().equals(m.name()));
            long cooldown=gateway.routingCooldownRemainingMs(m.id());
            if(cooldown>0){
                var previous=row.orElse(null);
                result.add(new Profile(m.id(),m.name(),m.type(),"COOLDOWN",previous==null?null:previous.latencyMs(),previous==null?null:previous.testedAt(),"近期实际供应商调用异常；自动路由暂时避让，约 "+((cooldown+999)/1000)+" 秒后重新读取状态。可主动复测。"));
                continue;
            }
            if(row.isEmpty())result.add(new Profile(m.id(),m.name(),m.type(),"UNTESTED",null,null,null));
            else{
                var p=row.get();
                String state=p.testedAt().isAfter(now)||!p.testedAt().isAfter(now.minus(Duration.ofHours(24)))||("RESPONDED".equals(p.state())&&(p.latencyMs()==null||p.latencyMs()<0))?"STALE":p.state();
                result.add(new Profile(m.id(),m.name(),m.type(),state,p.latencyMs(),p.testedAt(),p.error()));
            }
        }
        return result;
    }
    private final Set<String> activeProbes=java.util.concurrent.ConcurrentHashMap.newKeySet();
    public Map<String,Object> probe(String id){
        if(id==null||id.isBlank())throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"模型 ID 不合法");
        if(!activeProbes.add(id))throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,"该模型正在实测，请勿重复发起");
        try{return probeOnce(id);}finally{activeProbes.remove(id);}
    }
    private Map<String,Object> probeOnce(String id){
        final String name; final Object identity;
        synchronized(gateway){name=gateway.modelName(id);identity=gateway.configurationIdentity(id);}
        try{
            var answer=gateway.generateForConfiguration(id,identity,List.of(ModelGateway.message("user","Reply with OK.")),32);
            synchronized(gateway){
                if(identity!=gateway.configurationIdentity(id))throw new ResponseStatusException(HttpStatus.CONFLICT,"模型配置已变更，本次测试结果已作废，请重新实测");
                if(answer.content()==null||answer.content().isBlank()||!"stop".equals(answer.finishReason()))throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,"模型连接已响应，但未返回正常结束的有效文本，请检查模型配置");
                persist(id,name,"RESPONDED",answer.latencyMs(),null);
            }
            return Map.of("state","RESPONDED","latencyMs",answer.latencyMs(),"content",answer.content());
        }catch(ResponseStatusException e){
            // Local concurrency limits do not establish provider failure.
            synchronized(gateway){
                if(identity!=gateway.configurationIdentity(id))throw new ResponseStatusException(HttpStatus.CONFLICT,"模型配置已变更，本次测试结果已作废，请重新实测");
                if(!Set.of(409,429).contains(e.getStatusCode().value()))persist(id,name,"FAILED",null,e.getReason()==null||e.getReason().isBlank()?"模型探测异常（HTTP "+e.getStatusCode().value()+"）":e.getReason());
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
    public Profile select(){return select("LOCAL_FIRST");}
    public Profile select(String strategy){
        return select(profiles(),strategy).orElseThrow(()->new ResponseStatusException(HttpStatus.CONFLICT,"LOCAL_ONLY".equals(strategy)?"仅本地路由需要至少一个 24 小时内实测响应成功的本地模型":"自动路由需要至少一个 24 小时内实测响应成功的模型"));
    }
    public Profile selectByCapability(String complexity){
        synchronized(gateway){
            return selectByCapability(profiles(),new ModelCapabilityService(jdbc,gateway).list(),complexity)
                .orElseThrow(()->new ResponseStatusException(HttpStatus.CONFLICT,"没有近期实测成功且声明能力等级满足任务要求的模型"));
        }
    }
    public Optional<Profile> selectUpgrade(String currentId){
        synchronized(gateway){
            return selectUpgrade(profiles(),new ModelCapabilityService(jdbc,gateway).list(),currentId);
        }
    }
    static Optional<Profile> selectUpgrade(List<Profile> profiles,List<ModelCapabilityService.Profile> capabilities,String currentId){
        var ranks=new HashMap<String,Integer>();
        for(var c:capabilities)ranks.put(c.modelId(),tierRank(c.tier()));
        int current=ranks.getOrDefault(currentId,0);
        if(current==0||current>=3)return Optional.empty();
        Instant now=Instant.now();
        return profiles.stream().filter(p->"RESPONDED".equals(p.state())&&p.latencyMs()!=null&&p.latencyMs()>=0&&p.testedAt()!=null&&
            p.testedAt().isAfter(now.minus(Duration.ofHours(24)))&&!p.testedAt().isAfter(now)&&ranks.getOrDefault(p.modelId(),0)>current)
            .min(Comparator.<Profile>comparingInt(p->ranks.get(p.modelId())).thenComparingLong(Profile::latencyMs).thenComparing(Profile::modelId));
    }
    private static int tierRank(String tier){
        return switch(tier==null?"":tier){case "LIGHT"->1;case "STANDARD"->2;case "ADVANCED"->3;default->0;};
    }
    static Optional<Profile> selectByCapability(List<Profile> profiles,List<ModelCapabilityService.Profile> capabilities,String complexity){
        int required=switch(complexity==null?"":complexity){case "LOW"->1;case "MEDIUM"->2;case "HIGH"->3;default->throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"未知任务复杂度");};
        var ranks=new HashMap<String,Integer>();
        for(var c:capabilities)ranks.put(c.modelId(),tierRank(c.tier()));
        Instant now=Instant.now();
        return profiles.stream().filter(p->"RESPONDED".equals(p.state())&&p.latencyMs()!=null&&p.latencyMs()>=0&&p.testedAt()!=null&&
            p.testedAt().isAfter(now.minus(Duration.ofHours(24)))&&!p.testedAt().isAfter(now)&&ranks.getOrDefault(p.modelId(),0)>=required)
            .min(Comparator.<Profile>comparingInt(p->ranks.get(p.modelId())).thenComparingLong(Profile::latencyMs).thenComparing(Profile::modelId));
    }
    public Profile selectLowestCost(String currency,int inputEstimate,int outputBudget){
        if(currency==null||!Set.of("CNY","USD").contains(currency)||inputEstimate<1||inputEstimate>1000000||outputBudget<1||outputBudget>4096)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"成本路由需要有效币种、输入估算和输出预算");
        synchronized(gateway){
            return selectLowestCost(profiles(),new ModelPriceService(jdbc,gateway).list(),currency,inputEstimate,outputBudget)
                .orElseThrow(()->new ResponseStatusException(HttpStatus.CONFLICT,"没有近期实测成功且配置了指定币种单价的模型"));
        }
    }
    static Optional<Profile> selectLowestCost(List<Profile> profiles,List<ModelPriceService.Price> prices,String currency,int inputEstimate,int outputBudget){
        var rates=new HashMap<String,java.math.BigDecimal>();
        for(var price:prices){
            if(!currency.equals(price.currency()))continue;
            rates.put(price.modelId(),price.inputRate().multiply(java.math.BigDecimal.valueOf(inputEstimate))
                .add(price.outputRate().multiply(java.math.BigDecimal.valueOf(outputBudget))));
        }
        Instant now=Instant.now();
        return profiles.stream().filter(p->"RESPONDED".equals(p.state())&&p.latencyMs()!=null&&p.latencyMs()>=0&&p.testedAt()!=null&&
            p.testedAt().isAfter(now.minus(Duration.ofHours(24)))&&!p.testedAt().isAfter(now)&&rates.containsKey(p.modelId()))
            .min(Comparator.<Profile,java.math.BigDecimal>comparing(p->rates.get(p.modelId())).thenComparingLong(Profile::latencyMs).thenComparing(Profile::modelId));
    }
    static Optional<Profile> select(List<Profile> profiles){return select(profiles,"LOCAL_FIRST");}
    static Optional<Profile> select(List<Profile> profiles,String strategy){
        if(strategy==null||!Set.of("LOCAL_FIRST","LOW_LATENCY","LOCAL_ONLY").contains(strategy))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"不支持的路由策略");
        Instant now=Instant.now();
        return profiles.stream().filter(p->"RESPONDED".equals(p.state())&&p.latencyMs()!=null&&p.latencyMs()>=0&&p.testedAt()!=null&&
            p.testedAt().isAfter(now.minus(Duration.ofHours(24)))&&!p.testedAt().isAfter(now))
            .filter(p->!"LOCAL_ONLY".equals(strategy)||"LOCAL".equals(p.type()))
            .min(Comparator.<Profile>comparingInt(p->"LOCAL_FIRST".equals(strategy)&&!"LOCAL".equals(p.type())?1:0)
                .thenComparingLong(Profile::latencyMs).thenComparing(Profile::modelId));
    }
}
