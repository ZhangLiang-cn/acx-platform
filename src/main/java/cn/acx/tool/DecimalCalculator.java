package cn.acx.tool;

import java.math.BigDecimal;
import java.math.MathContext;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Bounded decimal arithmetic, without scripts or external execution. */
public final class DecimalCalculator {
    private DecimalCalculator(){}
    public record Result(String value,int precision,String rounding){}
    public static Result calculate(String operation,String left,String right){
        if(operation==null||!java.util.Set.of("ADD","SUBTRACT","MULTIPLY","DIVIDE").contains(operation))
            throw invalid("不支持的计算操作");
        var a=parse(left);var b=parse(right);
        if("DIVIDE".equals(operation)&&b.signum()==0)throw invalid("除数不能为零");
        var mc=MathContext.DECIMAL128;
        var value=switch(operation){
            case "ADD"->a.add(b,mc);
            case "SUBTRACT"->a.subtract(b,mc);
            case "MULTIPLY"->a.multiply(b,mc);
            case "DIVIDE"->a.divide(b,mc);
            default->throw invalid("不支持的计算操作");
        };
        return new Result(value.stripTrailingZeros().toPlainString(),mc.getPrecision(),mc.getRoundingMode().name());
    }
    private static BigDecimal parse(String text){
        if(text==null||text.length()>80||!text.matches("[+-]?[0-9]{1,40}(\\.[0-9]{1,30})?"))throw invalid("请输入有效的十进制数（不支持指数或表达式）");
        return new BigDecimal(text);
    }
    private static ResponseStatusException invalid(String reason){return new ResponseStatusException(HttpStatus.BAD_REQUEST,reason);}
}
