package cn.acx.cognitive;

import cn.acx.tool.DecimalCalculator;
import java.util.Optional;
import java.util.regex.Pattern;

/** Strict standalone arithmetic only. Never evaluates arbitrary expressions or instructions. */
public final class DeterministicArithmetic {
    private DeterministicArithmetic(){}
    private static final String NUMBER="([+-]?[0-9]{1,40}(?:\\.[0-9]{1,30})?)";
    private static final Pattern EXPRESSION=Pattern.compile("^(?:计算[：:]?\\s*)?"+NUMBER+"\\s*([+\\-*/×÷])\\s*"+NUMBER+"\\s*[=？?]?$");
    // Normalize only explicit arithmetic glyphs, never arbitrary compatibility characters.
    private static String normalize(String input){
        var out=new StringBuilder(input.length());
        for(int i=0;i<input.length();i++){
            char c=input.charAt(i);
            if(c>='０'&&c<='９')c=(char)('0'+c-'０');
            else c=switch(c){
                case '＋' -> '+';
                case '－','−' -> '-';
                case '＊' -> '*';
                case '／' -> '/';
                case '．' -> '.';
                case '＝' -> '=';
                case '\u3000' -> ' ';
                default -> c;
            };
            out.append(c);
        }
        return out.toString();
    }
    public static Optional<DecimalCalculator.Result> tryCalculate(String input){
        if(input==null||input.length()>180)return Optional.empty();
        var match=EXPRESSION.matcher(normalize(input).strip());
        if(!match.matches())return Optional.empty();
        String operation=switch(match.group(2)){
            case "+" -> "ADD";
            case "-" -> "SUBTRACT";
            case "*","×" -> "MULTIPLY";
            case "/","÷" -> "DIVIDE";
            default -> throw new IllegalStateException();
        };
        return Optional.of(DecimalCalculator.calculate(operation,match.group(1),match.group(3)));
    }
}
