package cn.acx.cognitive;

import cn.acx.context.ContextStore;
import java.text.Normalizer;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

/** Conservative exact lookup. Not an entailment engine: arbitrary prose and conditional rules abstain. */
final class ExactEvidence {
    private ExactEvidence(){}
    private static final String SUBJECT="[A-Za-z0-9][A-Za-z0-9_.-]{0,62}|[\\p{IsHan}]{1,32}";
    private static final String SCOPE="项目|产品|合同|账户|账号";
    private static final String NUMBER="[0-9]{1,12}(?:\\.[0-9]{1,5})?";
    private static final String UNIT="个工作日|工作日|小时|分钟|秒|天|日|个月|月|年|%|元|人|次";
    private static final String VALUE="("+NUMBER+")\\s*("+UNIT+")";
    private static final Pattern QUESTION=Pattern.compile("^\\s*(?:请问\\s*)?(?<subject>"+SUBJECT+")\\s*(?<scope>"+SCOPE+")\\s*(?:的\\s*)?(?<field>[\\p{IsHan}]{2,28}?)(?:是|为)?(?:多少(?:[\\p{IsHan}]{0,8})?|什么|几(?:[\\p{IsHan}]{0,8})?)\\s*(?:[?。！!]|$)");
    private static final Pattern OPTIONS=Pattern.compile("(?i)(?:^|[;:,。\\s])([A-H])\\s*[:=、.)]\\s*([^;。\\r\\n]{1,80})");
    private static final Pattern UNKNOWN=Pattern.compile("^(?:未知|无法确定|资料不足|证据不足|无法核实|unknown|insufficient evidence)$",Pattern.CASE_INSENSITIVE);
    private static final Pattern MARKER=Pattern.compile(
        "(?:只|仅)(?:能|可|允许|根据|按|依据|使用|限|基于).{0,16}(?:业务资料|资料|知识库|文档|证据)|(?:没有|缺乏|缺少|缺)\\s*(?:相关|可靠|充分|有效|匹配)?\\s*(?:内部资料|业务资料|资料|证据|依据).{0,10}(?:未知|不作答|无法确定|拒答|无法核实)|\\b(?:only|solely)\\b.{0,28}\\b(?:documents?|evidence|sources?)\\b",
        Pattern.CASE_INSENSITIVE);
    record Query(String subject,String scope,String field) {}
    record Result(String answer,ContextStore.ExactSource source,String excerpt,int chunk) {
        boolean supported(){return source!=null;}
    }

    static boolean explicitLanguage(String message){return MARKER.matcher(normalize(message)).find();}
    static Optional<Query> query(String message){
        var m=QUESTION.matcher(normalize(message));
        return m.find()?Optional.of(new Query(m.group("subject"),m.group("scope"),m.group("field").strip())):Optional.empty();
    }

    static Result verify(String message,Query query,List<ContextStore.ExactSource> candidates){
        if(candidates==null||candidates.size()>=101)return insufficient(message);
        String base=Pattern.quote(query.subject())+"\\s*"+Pattern.quote(query.scope())+"\\s*(?:的\\s*)?"+Pattern.quote(query.field());
        var direct=Pattern.compile("^"+base+"\\s*(?:是|为|等于|:|=)\\s*"+VALUE+"\\s*\\.?$",Pattern.CASE_INSENSITIVE);
        var within=Pattern.compile("^"+base+"\\s*(?:必须在|须在|应在)\\s*"+VALUE+"\\s*内(?:完成|执行|办理)\\s*\\.?$",Pattern.CASE_INSENSITIVE);
        // At most one unambiguous value. A competing statement for the same subject/field
        // that cannot be checked by this limited grammar also invalidates the deduction.
        var scopeField=Pattern.compile("(?<![A-Za-z0-9_.-])"+base,Pattern.CASE_INSENSITIVE);
        String value=null;ContextStore.ExactSource source=null;String excerpt=null;int chunk=0;
        for(var hit:candidates){
            var clauses=Pattern.compile("[^。!！?？;；\\r\\n]+").matcher(hit.text());
            while(clauses.find()){
                String rawClause=clauses.group();
                // NFKC only for comparison. Return the original stored excerpt for provenance.
                String clause=normalize(rawClause);
                if(!scopeField.matcher(clause).find())continue;
                var match=direct.matcher(clause);
                if(!match.matches()){match=within.matcher(clause);if(!match.matches())return insufficient(message);}
                String extracted=canonicalValue(match.group(1)+match.group(2));
                if(value!=null&&!value.equals(extracted))return insufficient(message);
                if(source==null){
                    value=extracted;source=hit;excerpt=rawClause.strip();
                    int start=hit.text().codePointCount(0,clauses.start())+rawClause.length()-rawClause.stripLeading().length();
                    int docLength=hit.text().codePointCount(0,hit.text().length());
                    // Chunk metadata points to the stored chunk covering the start of the quote.
                    chunk=Math.min(start/800,Math.max(0,(docLength-201)/800));
                }
            }
        }
        if(source==null)return insufficient(message);
        var options=options(message);
        if(options.isEmpty())return new Result(value,source,excerpt,chunk);
        String proved=value;
        var matched=options.entrySet().stream().filter(o->canonicalValue(o.getValue()).equals(proved)).toList();
        return matched.size()==1?new Result(matched.getFirst().getKey(),source,excerpt,chunk):insufficient(message);
    }
    static Result insufficient(String message){
        var unknowns=options(message).entrySet().stream().filter(o->UNKNOWN.matcher(o.getValue()).matches()).toList();
        return new Result(unknowns.size()==1?unknowns.getFirst().getKey():"证据不足，无法根据所选资料核实答案。",null,null,0);
    }
    private static LinkedHashMap<String,String> options(String message){
        String norm=normalize(message);
        int index=norm.indexOf("选项:");
        int offset=3;
        if(index<0){index=norm.toLowerCase(Locale.ROOT).indexOf("options:");offset=8;}
        var result=new LinkedHashMap<String,String>();
        if(index<0)return result;
        var m=OPTIONS.matcher(norm.substring(index+offset));
        while(m.find()){
            String key=m.group(1).toUpperCase(Locale.ROOT);
            if(result.putIfAbsent(key,m.group(2).strip())!=null){result.clear();return result;}
        }
        return result;
    }
    private static String canonicalValue(String s){
        var m=Pattern.compile("^"+VALUE+"$").matcher(s.strip());
        if(!m.matches())return s.strip();
        return new java.math.BigDecimal(m.group(1)).stripTrailingZeros().toPlainString()+m.group(2);
    }
    private static String normalize(String s){return Normalizer.normalize(s,Normalizer.Form.NFKC).strip();}
}
