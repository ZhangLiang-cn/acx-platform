package cn.acx.cognitive;

import java.util.*;
import java.util.regex.Pattern;

public final class TaskComplexity {
    private TaskComplexity(){}
    public record Assessment(String level,int score,List<String> reasons,String method){}
    private static final Pattern MULTI=Pattern.compile("比较|对比|逐步|多步骤|综合|分别|同时|\\b(?:compare|comparison|multi[- ]step|step by step)\\b",Pattern.CASE_INSENSITIVE);
    private static final Pattern TECH=Pattern.compile("算法|架构|证明|调试|源码|并发|数据库|数学推导|\\b(?:algorithms?|architecture|debug(?:ging)?|proofs?|concurrency)\\b",Pattern.CASE_INSENSITIVE);
    private static final Pattern VERIFY=Pattern.compile("核验|验证|引用|来源|审计|事实|\\b(?:verify|verification|citations?|audit|evidence)\\b",Pattern.CASE_INSENSITIVE);
    public static Assessment assess(String task,int skills,int references,boolean review){
        String text=task==null?"":task;
        int length=text.codePointCount(0,text.length()),score=0;
        var reasons=new ArrayList<String>();
        if(length>2000){score+=3;reasons.add("任务描述超过 2000 字符");}
        else if(length>400){score++;reasons.add("任务描述超过 400 字符");}
        if(MULTI.matcher(text).find()){score+=2;reasons.add("存在多步骤或比较要求");}
        if(TECH.matcher(text).find()){score+=2;reasons.add("存在技术或推导关键词");}
        if(VERIFY.matcher(text).find()){score+=2;reasons.add("存在证据或核验要求");}
        if(skills>1){score++;reasons.add("使用多个文本技能");}
        if(references>0){score++;reasons.add("引入检索资料");}
        if(review){score++;reasons.add("启用二次审查");}
        if(reasons.isEmpty())reasons.add("未识别到预设复杂度信号");
        return new Assessment(score>=5?"HIGH":score>=2?"MEDIUM":"LOW",score,List.copyOf(reasons),"RULES_V1");
    }
}
