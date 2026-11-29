package cn.acx.tool;

import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

@Service
public class LocalToolRegistry {
    public record Descriptor(String id,String name,String type,String description,List<String> operations,List<String> requiredArguments,int modelCalls){}
    public record Execution(String toolId,String status,Object result,long elapsedMs,int modelCalls){}
    private static final Descriptor DECIMAL=new Descriptor("decimal-calculator","十进制计算器","LOCAL_DETERMINISTIC","34 位有效数字的十进制算术",List.of("ADD","SUBTRACT","MULTIPLY","DIVIDE"),List.of("operation","left","right"),0);
    public List<Descriptor> list(){return List.of(DECIMAL);}
    public Execution execute(String id,Map<String,String> arguments){
        if(!DECIMAL.id().equals(id))throw new ResponseStatusException(HttpStatus.NOT_FOUND,"工具不存在");
        if(arguments==null||!arguments.keySet().equals(Set.copyOf(DECIMAL.requiredArguments())))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"工具参数不完整或包含未知字段");
        long started=System.nanoTime();
        var result=DecimalCalculator.calculate(arguments.get("operation"),arguments.get("left"),arguments.get("right"));
        return new Execution(id,"COMPLETED",result,(System.nanoTime()-started)/1_000_000,0);
    }
}
