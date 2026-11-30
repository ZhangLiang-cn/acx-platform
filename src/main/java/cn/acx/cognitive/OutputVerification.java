package cn.acx.cognitive;

import java.util.ArrayList;
import java.util.List;

/** Deterministic output checks. No model calls and no semantic truth claims. */
public final class OutputVerification {
    private OutputVerification(){}
    public record Finding(String code,String severity,String message){}
    public record Report(String status,List<Finding> findings){}
    public static boolean hasVisibleOutput(String output){
        return output!=null&&output.codePoints().anyMatch(c->!Character.isWhitespace(c)&&!Character.isSpaceChar(c)&&Character.getType(c)!=Character.FORMAT&&!Character.isISOControl(c)&&!(c>=0xD800&&c<=0xDFFF));
    }
    public static boolean hasInvalidEncoding(String output){
        return output!=null&&output.codePoints().anyMatch(c->(Character.isISOControl(c)&&c!='\n'&&c!='\r'&&c!='\t')||(c>=0xD800&&c<=0xDFFF));
    }
    public static boolean exceedsOutputCap(Long completionTokens,Integer cap){
        return completionTokens!=null&&cap!=null&&cap>0&&completionTokens>cap;
    }
    public static Report inspectAttempts(Report report,Integer cap,List<CognitiveService.Attempt> attempts){
        if(cap==null||cap<=0||attempts==null||attempts.isEmpty())return report;
        var findings=new ArrayList<>(report.findings());
        int exceeded=0,unknown=0;
        for(var attempt:attempts){
            if(exceedsOutputCap(attempt.completionTokens(),cap))exceeded++;
            else if(attempt.completionTokens()==null||attempt.completionTokens()<0)unknown++;
        }
        if(exceeded>0)findings.add(new Finding("OUTPUT_CAP_EXCEEDED","ERROR",exceeded+" 次模型调用报告输出用量超过单次请求上限；不代表账单错误"));
        if(unknown>0)findings.add(new Finding("OUTPUT_CAP_UNVERIFIED","NOTICE",unknown+" 次模型调用输出用量未知，无法核验预算"));
        if(exceeded==0&&unknown==0)return report;
        return new Report(exceeded>0||"FAILED".equals(report.status())?"FAILED":"REVIEW",List.copyOf(findings));
    }
    public static Report inspect(String output,String finishReason,int recognized,int unknown,int available){
        var findings=new ArrayList<Finding>();
        if(!hasVisibleOutput(output))findings.add(new Finding("EMPTY_OUTPUT","ERROR","模型未返回有效文本"));
        if(!"stop".equals(finishReason))findings.add(new Finding("INCOMPLETE_OUTPUT","ERROR","模型未明确正常结束"));
        if(hasInvalidEncoding(output))
            findings.add(new Finding("INVALID_TEXT_ENCODING","ERROR","输出包含异常控制字符或不完整 Unicode 字符，请核对模型响应"));
        if(recognized<0||unknown<0||available<0||recognized>available)
            findings.add(new Finding("INVALID_AUDIT","ERROR","引用统计数据不一致，无法确认验证结果"));
        if(unknown>0)findings.add(new Finding("UNKNOWN_CITATIONS","ERROR","存在 "+unknown+" 个未知引用标签"));
        if(available>0&&recognized==0) findings.add(new Finding("NO_REFERENCE_LABELS","NOTICE","已提供参考资料，但回答未引用来源标签"));
        String status=findings.stream().anyMatch(f->"ERROR".equals(f.severity()))?"FAILED":findings.isEmpty()?"PASSED":"REVIEW";
        return new Report(status,List.copyOf(findings));
    }
}
