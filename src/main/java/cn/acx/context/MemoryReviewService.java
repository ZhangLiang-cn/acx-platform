package cn.acx.context;

import cn.acx.evaluation.EvaluationService;
import java.text.Normalizer;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/** Local advisory review. Scores are lexical overlap, never a semantic contradiction verdict. */
@Service
public class MemoryReviewService {
    private static final int LIMIT=10;
    private static final double MIN_OVERLAP=0.55;
    public record Request(String title,String content,UUID excludeId){}
    public record Candidate(UUID id,String title,String source,String content,int revision){}
    public record Match(UUID id,String title,String source,int revision,String reason,double overlap,String excerpt){}
    public record Report(List<Match> matches,int reviewed,int matching,boolean truncated,String method){}
    private final JdbcTemplate jdbc;
    public MemoryReviewService(JdbcTemplate jdbc){this.jdbc=jdbc;}

    public Report review(Request request){
        if(request==null)throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST,"缺少记忆审查内容");
        EvaluationService.validate(request.title(),120,"标题");
        ContextStore.validateContent(request.content());
        var existing=jdbc.query("""
            SELECT id,title,source,content,revision FROM acx_context_items
            WHERE kind='MEMORY' AND id IS DISTINCT FROM CAST(? AS uuid)
            ORDER BY id
            """,(rs,n)->new Candidate(rs.getObject(1,UUID.class),rs.getString(2),rs.getString(3),rs.getString(4),rs.getInt(5)),request.excludeId());
        return compare(request,existing);
    }
    static Report compare(Request request,List<Candidate> candidates){
        String title=normalize(request.title()),body=normalize(request.content());
        Set<String> terms=ContextStore.terms(body);
        var matches=new ArrayList<Match>();
        for(var row:candidates){
            if(row.id().equals(request.excludeId()))continue;
            String other=normalize(row.content());
            double score=overlap(terms,ContextStore.terms(other));
            String reason=request.content().equals(row.content())?"EXACT_BODY":
                body.equals(other)?"NORMALIZED_BODY":
                title.equals(normalize(row.title()))?"SAME_TITLE":
                score>=MIN_OVERLAP&&terms.size()>=3?"LEXICAL_OVERLAP":null;
            if(reason!=null)matches.add(new Match(row.id(),row.title(),row.source(),row.revision(),reason,score,excerpt(row.content())));
        }
        matches.sort(Comparator.comparingInt((Match m)->priority(m.reason())).thenComparing(Comparator.comparingDouble(Match::overlap).reversed()).thenComparing(Match::id));
        return new Report(List.copyOf(matches.subList(0,Math.min(LIMIT,matches.size()))),
            (int)candidates.stream().filter(c->!c.id().equals(request.excludeId())).count(),matches.size(),matches.size()>LIMIT,"LOCAL_LEXICAL_V1");
    }
    static String normalize(String value){return Normalizer.normalize(value,Normalizer.Form.NFKC).strip().toLowerCase(Locale.ROOT).replaceAll("(?U)\\s+"," ");}
    static double overlap(Set<String> a,Set<String> b){
        if(a.isEmpty()||b.isEmpty())return 0;
        long common=a.stream().filter(b::contains).count();
        return (double)common/(a.size()+b.size()-common);
    }
    private static int priority(String reason){return switch(reason){case "EXACT_BODY"->0;case "NORMALIZED_BODY"->1;case "SAME_TITLE"->2;default->3;};}
    private static String excerpt(String content){
        int count=content.codePointCount(0,content.length());
        return count<=320?content:content.substring(0,content.offsetByCodePoints(0,320))+"…";
    }
}
