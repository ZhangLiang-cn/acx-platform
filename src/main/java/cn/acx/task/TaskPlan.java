package cn.acx.task;

import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Strict, bounded DAG format. No executable commands or tool dispatch. */
public final class TaskPlan {
    public record Step(int number,List<Integer> dependencies,String instruction){}
    private static final tools.jackson.databind.json.JsonMapper JSON=tools.jackson.databind.json.JsonMapper.builder()
        .enable(tools.jackson.databind.DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
        .enable(tools.jackson.core.StreamReadFeature.STRICT_DUPLICATE_DETECTION).build();
    private TaskPlan(){}
    public static List<Step> parse(String raw){
        if(raw==null||raw.length()>8000||cn.acx.cognitive.OutputVerification.hasInvalidEncoding(raw))throw invalid();
        if(raw.stripLeading().startsWith("["))return parseJson(raw);
        List<Step> steps=new ArrayList<>();
        for(String line:raw.strip().split("\\R")){
            if(line.isBlank())continue;
            String[] fields=line.split("\\|",3);
            if(fields.length!=3||steps.size()>=4)throw invalid();
            int n=steps.size()+1;
            if(!fields[0].strip().equals(Integer.toString(n)))throw invalid();
            List<Integer> deps=new ArrayList<>();
            String dep=fields[1].strip();
            if(!dep.equals("-")){
                for(String d:dep.split(",",-1)){
                    if(!d.strip().matches("[1-4]"))throw invalid();
                    int id=Integer.parseInt(d.strip());
                    if(id>=n||deps.contains(id))throw invalid();
                    deps.add(id);
                }
            }
            String instruction=fields[2].strip();
            if(!cn.acx.cognitive.OutputVerification.hasVisibleOutput(instruction)||instruction.length()>1000)throw invalid();
            steps.add(new Step(n,List.copyOf(deps),instruction));
        }
        try{return validateGraph(steps);}catch(IllegalArgumentException e){throw invalid();}
    }
    private static List<Step> parseJson(String raw){
        try{
            var root=JSON.readTree(raw);
            if(root==null||!root.isArray()||root.size()<2||root.size()>4)throw invalid();
            var steps=new ArrayList<Step>();
            for(var element:root){
                if(!element.isObject()||element.size()!=3)throw invalid();
                var n=element.path("number");
                var deps=element.path("dependencies");
                var instruction=element.path("instruction");
                if(!n.isIntegralNumber()||!n.canConvertToInt()||!deps.isArray()||deps.size()>3||!instruction.isTextual())throw invalid();
                var ids=new ArrayList<Integer>();
                for(var d:deps){
                    if(!d.isIntegralNumber()||!d.canConvertToInt())throw invalid();
                    ids.add(d.intValue());
                }
                steps.add(new Step(n.intValue(),List.copyOf(ids),instruction.asText().strip()));
            }
            return validateGraph(steps);
        }catch(tools.jackson.core.JacksonException|IllegalArgumentException e){throw invalid();}
    }
    /** Reused for persisted plans, not just newly generated model text. */
    static List<Step> validateGraph(List<Step> steps){
        if(steps==null||steps.size()<2||steps.size()>4)throw new IllegalArgumentException("Invalid node count");
        for(int i=0;i<steps.size();i++){
            var step=steps.get(i);
            if(step==null||step.number()!=i+1||step.dependencies()==null
                ||step.dependencies().stream().anyMatch(d->d==null||d<1||d>=step.number())
                ||new HashSet<>(step.dependencies()).size()!=step.dependencies().size()
                ||!cn.acx.cognitive.OutputVerification.hasVisibleOutput(step.instruction())
                ||cn.acx.cognitive.OutputVerification.hasInvalidEncoding(step.instruction())
                ||step.instruction().length()>1000)throw new IllegalArgumentException("Invalid node");
        }
        Set<Integer> reachable=new HashSet<>();
        collect(steps,steps.size(),reachable);
        if(reachable.size()!=steps.size())throw new IllegalArgumentException("Disconnected graph");
        return List.copyOf(steps);
    }
    private static void collect(List<Step> steps,int n,Set<Integer> seen){
        if(seen.add(n))for(int d:steps.get(n-1).dependencies())collect(steps,d,seen);
    }
    public static List<Integer> dependencies(String encoded){
        if(encoded==null)throw new IllegalArgumentException("Missing persisted dependencies");
        if(encoded.isEmpty())return List.of();
        if(!encoded.matches("[1-4](,[1-4])*"))throw new IllegalArgumentException("Invalid persisted dependencies");
        return Arrays.stream(encoded.split(",",-1)).map(Integer::parseInt).toList();
    }
    public static String encode(List<Integer> dependencies){
        return String.join(",",dependencies.stream().map(String::valueOf).toList());
    }
    private static ResponseStatusException invalid(){
        return new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,"模型返回的计划不符合 DAG 格式；没有创建任务，也没有自动重复计费调用");
    }
}
