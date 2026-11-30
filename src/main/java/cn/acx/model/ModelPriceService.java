package cn.acx.model;

import java.math.BigDecimal;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

@Service
public class ModelPriceService {
    public record Rate(String currency,BigDecimal inputRate,BigDecimal outputRate){}
    public record Price(String modelId,String modelName,String currency,BigDecimal inputRate,BigDecimal outputRate,String updatedAt){}
    private final JdbcTemplate jdbc;
    private final ModelGateway gateway;
    public ModelPriceService(JdbcTemplate jdbc,ModelGateway gateway){this.jdbc=jdbc;this.gateway=gateway;}
    static void validate(Rate rate){
        if(rate==null||rate.currency()==null||!Set.of("CNY","USD").contains(rate.currency())||!valid(rate.inputRate())||!valid(rate.outputRate()))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"价格须为 CNY 或 USD，每百万 Token 单价 0–1000000，最多八位小数");
    }
    private static boolean valid(BigDecimal n){return n!=null&&n.signum()>=0&&n.compareTo(BigDecimal.valueOf(1000000))<=0&&n.stripTrailingZeros().scale()<=8;}
    public List<Price> list(){
        synchronized(gateway){
            var names=new HashMap<String,String>();
            gateway.list().forEach(m->names.put(m.id(),m.name()));
            return jdbc.query("SELECT model_id,model_name,currency,input_rate,output_rate,updated_at FROM acx_model_prices ORDER BY model_id",
                (rs,i)->new Price(rs.getString(1),rs.getString(2),rs.getString(3),rs.getBigDecimal(4),rs.getBigDecimal(5),rs.getString(6)))
                .stream().filter(p->Objects.equals(names.get(p.modelId()),p.modelName())).toList();
        }
    }
    public Price save(String id,Rate rate){
        validate(rate);
        synchronized(gateway){
            String name=gateway.modelName(id);
            jdbc.update("""
                INSERT INTO acx_model_prices(model_id,model_name,currency,input_rate,output_rate)
                VALUES (?,?,?,?,?) ON CONFLICT(model_id) DO UPDATE SET model_name=excluded.model_name,
                currency=excluded.currency,input_rate=excluded.input_rate,output_rate=excluded.output_rate,updated_at=now()
                """,id,name,rate.currency(),rate.inputRate(),rate.outputRate());
            return list().stream().filter(p->p.modelId().equals(id)).findFirst().orElseThrow();
        }
    }
    public void delete(String id){
        synchronized(gateway){gateway.modelName(id);jdbc.update("DELETE FROM acx_model_prices WHERE model_id=?",id);}
    }
}
