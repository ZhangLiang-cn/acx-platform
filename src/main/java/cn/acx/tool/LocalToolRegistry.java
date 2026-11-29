package cn.acx.tool;

import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

@Service
public class LocalToolRegistry {
    public record Descriptor(String id,String name,String type,String description,List<String> operations,List<String> requiredArguments,int modelCalls){}
    public record Execution(String toolId,String status,Object result,long elapsedMs,int modelCalls){}
    public record TextStatistics(int codePoints,int nonWhitespaceCodePoints,int lines,int utf8Bytes){}
    private static final Descriptor DECIMAL=new Descriptor("decimal-calculator","十进制计算器","LOCAL_DETERMINISTIC","34 位有效数字的十进制算术",List.of("ADD","SUBTRACT","MULTIPLY","DIVIDE"),List.of("operation","left","right"),0);
    private static final Descriptor TEXT=new Descriptor("text-statistics","文本统计","LOCAL_DETERMINISTIC","统计 Unicode 字符、非空白字符、行数与 UTF-8 字节",List.of(),List.of("text"),0);
    private static final List<Descriptor> TOOLS=List.of(DECIMAL,TEXT);
    public List<Descriptor> list(){return TOOLS;}
    public Execution execute(String id,Map<String,String> arguments){
        var descriptor=TOOLS.stream().filter(t->t.id().equals(id)).findFirst().orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"工具不存在"));
        if(arguments==null||!arguments.keySet().equals(Set.copyOf(descriptor.requiredArguments())))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"工具参数不完整或包含未知字段");
        long started=System.nanoTime();
        Object result=switch(id){
            case "decimal-calculator"->DecimalCalculator.calculate(arguments.get("operation"),arguments.get("left"),arguments.get("right"));
            case "text-statistics"->statistics(arguments.get("text"));
            default->throw new ResponseStatusException(HttpStatus.NOT_FOUND,"工具不存在");
        };
        return new Execution(id,"COMPLETED",result,(System.nanoTime()-started)/1_000_000,0);
    }
    static TextStatistics statistics(String text){
        if(text==null||text.length()>64000)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"文本不能为空值或超过 64000 UTF-16 单元");
        if(cn.acx.cognitive.OutputVerification.hasInvalidEncoding(text))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"文本包含异常编码");
        String normalized=text.replace("\r\n","\n").replace('\r','\n');
        int lines=normalized.isEmpty()?0:1+(int)normalized.chars().filter(c->c=='\n').count();
        return new TextStatistics(text.codePointCount(0,text.length()),(int)text.codePoints().filter(c->!Character.isWhitespace(c)&&!Character.isSpaceChar(c)).count(),lines,text.getBytes(java.nio.charset.StandardCharsets.UTF_8).length);
    }
}
