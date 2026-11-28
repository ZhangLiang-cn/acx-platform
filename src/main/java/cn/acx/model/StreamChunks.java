package cn.acx.model;

import java.util.*;
import java.util.function.Consumer;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

/** Decode the OpenAI-compatible text-only stream, never exposing raw provider errors. */
final class StreamChunks {
    private static final JsonMapper JSON=JsonMapper.builder().build();
    private final Consumer<String> sink;
    private final long started;
    private final StringBuilder text=new StringBuilder();
    private Long firstTextMs,prompt,completion,total;
    private String reason;
    StreamChunks(Consumer<String> sink,long started){this.sink=sink;this.started=started;}
    private static ResponseStatusException invalid(){return new ResponseStatusException(HttpStatus.BAD_GATEWAY,"供应商流式数据格式异常");}
    void accept(String payload){
        Map<?,?> root;
        try{root=JSON.readValue(payload,Map.class);}catch(Exception e){throw invalid();}
        if(root==null||root.get("error")!=null)throw invalid();
        if(root.get("usage") instanceof Map<?,?> u){
            prompt=ModelGateway.number(u.get("prompt_tokens"));
            completion=ModelGateway.number(u.get("completion_tokens"));
            total=ModelGateway.number(u.get("total_tokens"));
            if(prompt!=null&&completion!=null){
                try{long sum=Math.addExact(prompt,completion);
                    if(!u.containsKey("total_tokens"))total=sum;
                    else if(total!=null&&total!=sum)total=null;
                }catch(ArithmeticException e){total=null;}
            }
        }
        if(!(root.get("choices") instanceof List<?> choices))throw invalid();
        if(choices.isEmpty())return;
        if(reason!=null||choices.size()!=1||!(choices.getFirst() instanceof Map<?,?> c))throw invalid();
        if(c.get("index")!=null&&(!Objects.equals(ModelGateway.number(c.get("index")),0L)))throw invalid();
        if(c.get("finish_reason")!=null&&(!(c.get("finish_reason") instanceof String f)||f.isBlank()))throw invalid();
        if(c.get("finish_reason") instanceof String value){
            if(reason!=null&&!reason.equals(value))throw invalid();
            reason=value;
        }
        if(c.get("delta") instanceof Map<?,?> d){
            Object value=d.get("content");
            if(value!=null&&!(value instanceof String))throw invalid();
            if(value instanceof String part&&!part.isEmpty()){
                if(text.length()+part.length()>131072)throw invalid();
                if(firstTextMs==null)firstTextMs=(System.nanoTime()-started)/1_000_000;
                text.append(part);sink.accept(part);
            }
        }else if(c.get("delta")!=null)throw invalid();
    }
    ModelGateway.StreamAnswer finish(){
        if(reason==null||text.isEmpty())throw invalid();
        return new ModelGateway.StreamAnswer(text.toString(),total,prompt,completion,reason,(System.nanoTime()-started)/1_000_000,firstTextMs);
    }
}
