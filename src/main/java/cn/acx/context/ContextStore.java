package cn.acx.context;

import cn.acx.evaluation.EvaluationService;
import java.util.*;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class ContextStore {
    public record Create(String kind,String title,String source,String content) {}
    public record Item(UUID id,String kind,String title,String source,String content,int revision) {
        public Item(UUID id,String kind,String title,String source,String content){this(id,kind,title,source,content,1);}
    }
    public record Update(String title,String source,String content,int revision) {}
    public record Restore(int targetRevision,int expectedRevision) {}
    private static final int HISTORY_LIMIT=20;
    public record Summary(UUID id,String kind,String title,String source,int chars,String createdAt) {}
    public record Hit(UUID id,String kind,String title,String source,int chunk,String text,double score,int matchedTerms,int queryTerms,boolean exactPhrase) {
        public Hit(UUID id,String kind,String title,String source,int chunk,String text,double score){this(id,kind,title,source,chunk,text,score,0,0,false);}
    }
    private final JdbcTemplate jdbc;
    private static final Pattern WORD=Pattern.compile("[a-z0-9_]+|[\\p{IsHan}]+");
    public ContextStore(JdbcTemplate jdbc){this.jdbc=jdbc;}

    public List<Summary> list(String kind){
        checkKind(kind);
        return jdbc.query("SELECT id,kind,title,source,char_length(content),created_at FROM acx_context_items WHERE kind=? ORDER BY created_at DESC",
            (rs,n)->new Summary(rs.getObject(1,UUID.class),rs.getString(2),rs.getString(3),rs.getString(4),rs.getInt(5),rs.getString(6)),kind);
    }
    public Item get(UUID id){
        return jdbc.query("SELECT id,kind,title,source,content,revision FROM acx_context_items WHERE id=?",
            (rs,n)->new Item(rs.getObject(1,UUID.class),rs.getString(2),rs.getString(3),rs.getString(4),rs.getString(5),rs.getInt(6)),id)
            .stream().findFirst().orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"资料不存在"));
    }
    @Transactional
    public synchronized Item create(Create input){
        if(input==null)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"缺少资料");
        checkKind(input.kind());
        validateField(input.title(),120,"标题");
        validateField(input.source(),300,"来源");
        validateContent(input.content());
        // Single-instance preview; cap storage to bound in-process retrieval.
        jdbc.execute("LOCK TABLE acx_context_items IN SHARE ROW EXCLUSIVE MODE");
        if("MEMORY".equals(input.kind()))rejectDuplicateMemory(input.content(),null);
        Long count=jdbc.queryForObject("SELECT count(*) FROM acx_context_items",Long.class);
        if(count!=null&&count>=100)throw new ResponseStatusException(HttpStatus.CONFLICT,"当前版本最多保存 100 条资料");
        UUID id=UUID.randomUUID();
        // Preserve the submitted source, including meaningful leading indentation.
        String text=input.content();
        jdbc.update("INSERT INTO acx_context_items(id,kind,title,source,content) VALUES (?,?,?,?,?)",
            id,input.kind(),input.title().strip(),input.source().strip(),text);
        var chunks=split(text);
        for(int i=0;i<chunks.size();i++)jdbc.update("INSERT INTO acx_context_chunks(item_id,chunk_index,content) VALUES (?,?,?)",id,i,chunks.get(i));
        return get(id);
    }
    @Transactional
    public Item update(UUID id,Update input){
        if(input==null||input.revision()<1)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"缺少有效资料版本");
        validateField(input.title(),120,"标题");
        validateField(input.source(),300,"来源");
        validateContent(input.content());
        // Acquire the same table lock as create before the row lock, preserving write ordering.
        jdbc.execute("LOCK TABLE acx_context_items IN SHARE ROW EXCLUSIVE MODE");
        var rows=jdbc.query("SELECT content,revision,kind,title,source FROM acx_context_items WHERE id=? FOR UPDATE",
            (rs,n)->new Object[]{rs.getString(1),rs.getInt(2),rs.getString(3),rs.getString(4),rs.getString(5)},id);
        if(rows.isEmpty())throw new ResponseStatusException(HttpStatus.NOT_FOUND,"资料不存在");
        var row=rows.getFirst();
        if((Integer)row[1]!=input.revision())throw new ResponseStatusException(HttpStatus.CONFLICT,"资料已被更新，请重新读取后合并修改");
        if(input.revision()==Integer.MAX_VALUE)throw new ResponseStatusException(HttpStatus.CONFLICT,"资料版本已达到上限");
        if("MEMORY".equals(row[2])&&!input.content().equals(row[0]))rejectDuplicateMemory(input.content(),id);
        // A no-op must not consume a revision or evict a recoverable snapshot.
        if(input.title().strip().equals(row[3])&&input.source().strip().equals(row[4])&&input.content().equals(row[0]))return get(id);
        jdbc.update("INSERT INTO acx_context_revisions(item_id,revision,title,source,content) VALUES (?,?,?,?,?)",
            id,row[1],row[3],row[4],row[0]);
        jdbc.update("DELETE FROM acx_context_revisions WHERE item_id=? AND revision<=?",id,input.revision()-HISTORY_LIMIT);
        jdbc.update("UPDATE acx_context_items SET title=?,source=?,content=?,revision=revision+1 WHERE id=?",
            input.title().strip(),input.source().strip(),input.content(),id);
        if(!input.content().equals(row[0])){
            // Cascading deletion invalidates embeddings before rebuilding lexical chunks.
            jdbc.update("DELETE FROM acx_context_chunks WHERE item_id=?",id);
            var chunks=split(input.content());
            for(int i=0;i<chunks.size();i++)jdbc.update("INSERT INTO acx_context_chunks(item_id,chunk_index,content) VALUES (?,?,?)",id,i,chunks.get(i));
        }
        return get(id);
    }
    public record RevisionSummary(int revision,String title,String source,int chars,String savedAt) {}
    public record Revision(int revision,String title,String source,String content,String savedAt) {}
    @Transactional(readOnly=true)
    public List<RevisionSummary> history(UUID id){
        get(id);
        return jdbc.query("""
            SELECT revision,title,source,char_length(content),saved_at FROM acx_context_revisions
            WHERE item_id=? ORDER BY revision DESC LIMIT 20
            """,(rs,n)->new RevisionSummary(rs.getInt(1),rs.getString(2),rs.getString(3),rs.getInt(4),rs.getString(5)),id);
    }
    @Transactional(readOnly=true)
    public Revision revision(UUID id,int version){
        return jdbc.query("""
            SELECT revision,title,source,content,saved_at FROM acx_context_revisions
            WHERE item_id=? AND revision=?
            """,(rs,n)->new Revision(rs.getInt(1),rs.getString(2),rs.getString(3),rs.getString(4),rs.getString(5)),id,version)
            .stream().findFirst().orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"历史版本不存在或已超过保留上限"));
    }
    @Transactional
    public Item restore(UUID id,Restore request){
        if(request==null||request.targetRevision()<1||request.expectedRevision()<1)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"缺少有效历史版本或当前版本");
        // Serialize with update/create before reading the snapshot, not after.
        jdbc.execute("LOCK TABLE acx_context_items IN SHARE ROW EXCLUSIVE MODE");
        var current=get(id);
        if(current.revision()!=request.expectedRevision())
            throw new ResponseStatusException(HttpStatus.CONFLICT,"资料已被更新，请重新读取");
        var historical=revision(id,request.targetRevision());
        return update(id,new Update(historical.title(),historical.source(),historical.content(),request.expectedRevision()));
    }
    // Exact body equality only. No semantic conflict inference or automatic merging.
    private void rejectDuplicateMemory(String content,UUID exclude){
        var duplicate=jdbc.query("""
            SELECT id FROM acx_context_items
            WHERE kind='MEMORY' AND content=? AND id IS DISTINCT FROM CAST(? AS uuid)
            ORDER BY created_at,id LIMIT 1
            """,(rs,n)->rs.getObject(1,UUID.class),content,exclude);
        if(!duplicate.isEmpty())throw new ResponseStatusException(HttpStatus.CONFLICT,"已有正文完全相同的长期记忆，请查看现有记录并按需修订，不自动合并");
    }
    @Transactional
    public void delete(UUID id){
        if(jdbc.update("DELETE FROM acx_context_items WHERE id=?",id)==0)
            throw new ResponseStatusException(HttpStatus.NOT_FOUND,"资料不存在");
    }
    public record SearchResult(List<Hit> hits,int rankedCandidates,int duplicatesSkipped,int documentLimitSkipped) {}
    public List<Hit> search(String query,boolean knowledge,boolean memory){
        return searchDetailed(query,knowledge,memory).hits();
    }
    public SearchResult searchDetailed(String query,boolean knowledge,boolean memory){
        EvaluationService.validate(query,16000,"检索问题");
        if(!knowledge&&!memory)return new SearchResult(List.of(),0,0,0);
        var terms=terms(query);
        if(terms.isEmpty())return new SearchResult(List.of(),0,0,0);
        return diversifyDetailed(rank(candidates(knowledge,memory),query));
    }
    /**
     * Bounded, local-only candidate scan for exact evidence mode. BM25 top-k can omit a conflicting
     * source. The verifier requires a statement in the body, not merely a title or word overlap.
     */
    public record ExactSource(UUID id,String kind,String title,String source,String text) {}
    public List<ExactSource> exactEvidenceCandidates(String subject,boolean knowledge,boolean memory){
        if(subject==null||subject.isBlank()||subject.length()>64||(!knowledge&&!memory))return List.of();
        // Scan whole bounded documents, so a chunk boundary cannot erase a qualifier.
        return jdbc.query("""
            SELECT i.id,i.kind,i.title,i.source,i.content
            FROM acx_retrievable_context_items i
            WHERE ((i.kind='KNOWLEDGE' AND ?) OR (i.kind='MEMORY' AND ?))
              AND (strpos(lower(i.content), lower(?))>0 OR strpos(lower(i.title), lower(?))>0)
            ORDER BY i.id
            LIMIT 101
            """,(rs,n)->new ExactSource(rs.getObject(1,UUID.class),rs.getString(2),rs.getString(3),rs.getString(4),rs.getString(5)),
            knowledge,memory,subject,subject);
    }
    List<Hit> candidates(boolean knowledge,boolean memory){
        return jdbc.query("""
            SELECT i.id,i.kind,i.title,i.source,c.chunk_index,c.content
            FROM acx_retrievable_context_items i JOIN acx_context_chunks c ON i.id=c.item_id
            WHERE (i.kind='KNOWLEDGE' AND ?) OR (i.kind='MEMORY' AND ?)
            """,(rs,n)->new Hit(rs.getObject(1,UUID.class),rs.getString(2),rs.getString(3),rs.getString(4),rs.getInt(5),rs.getString(6),0),knowledge,memory);
    }
    static List<Hit> rank(List<Hit> hits,String query){
        var terms=terms(query);
        if(terms.isEmpty())return List.of();
        // Local BM25 ranking: term frequency, corpus rarity, length normalization.
        // Titles are a separate bounded boost; no external embedding request.
        var frequencies=new HashMap<String,Integer>();
        var indexed=new ArrayList<Map<String,Integer>>();
        var titles=new ArrayList<Set<String>>();
        var singleHan=new HashMap<Integer,String>();
        for(String word:terms)if(word.codePointCount(0,word.length())==1&&Character.UnicodeScript.of(word.codePointAt(0))==Character.UnicodeScript.HAN)singleHan.put(word.codePointAt(0),word);
        var phrasePattern=compilePhrase(query);
        double totalLength=0;
        for(var hit:hits){
            var t=termCounts(hit.text());var title=terms(hit.title());
            if(!singleHan.isEmpty()){
                var counts=new HashMap<String,Integer>();
                hit.text().codePoints().forEach(cp->{String word=singleHan.get(cp);if(word!=null)counts.merge(word,1,Integer::sum);});
                t.putAll(counts);
                hit.title().codePoints().forEach(cp->{String word=singleHan.get(cp);if(word!=null)title.add(word);});
            }
            indexed.add(t);titles.add(title);
            totalLength+=t.values().stream().mapToInt(Integer::intValue).sum();
            for(String word:terms)if(t.containsKey(word)||title.contains(word))frequencies.merge(word,1,Integer::sum);
        }
        double avg=Math.max(1,totalLength/Math.max(1,hits.size()));
        var ranked=new ArrayList<Hit>();
        for(int i=0;i<hits.size();i++){
            var hit=hits.get(i);var counts=indexed.get(i);double score=0;int matched=0;
            int length=counts.values().stream().mapToInt(Integer::intValue).sum();
            for(String word:terms){
                int tf=counts.getOrDefault(word,0);
                boolean title=titles.get(i).contains(word);
                if(tf==0&&!title)continue;
                matched++;
                double idf=Math.log1p((hits.size()-frequencies.get(word)+0.5)/(frequencies.get(word)+0.5));
                score+=idf*(bm25(tf,length,avg)+(title?0.75:0));
            }
            if(score>0){
                boolean phrase=matchesPhrase(phrasePattern,hit.text())||matchesPhrase(phrasePattern,hit.title());
                score*=1+0.25*matched/terms.size()+(phrase?0.35:0);
                ranked.add(new Hit(hit.id(),hit.kind(),hit.title(),hit.source(),hit.chunk(),hit.text(),score,matched,terms.size(),phrase));
            }
        }
        ranked.sort(Comparator.comparingDouble(Hit::score).reversed().thenComparing(Hit::id).thenComparingInt(Hit::chunk));
        return List.copyOf(ranked);
    }
    static boolean exactPhrase(String query,String candidate){return matchesPhrase(compilePhrase(query),candidate);}
    private static Pattern compilePhrase(String query){
        String q=query.strip().toLowerCase(Locale.ROOT).replaceAll("\\s+"," ");
        if(q.length()<2||q.length()>120)return null;
        // Latin phrases require word boundaries; Han phrases match contiguous text.
        String boundary="[a-z0-9_]";
        String expression=(q.substring(0,1).matches(boundary)?"(?<![a-z0-9_])":"")+Pattern.quote(q)+(q.substring(q.length()-1).matches(boundary)?"(?![a-z0-9_])":"");
        return Pattern.compile(expression);
    }
    private static boolean matchesPhrase(Pattern pattern,String candidate){
        return pattern!=null&&pattern.matcher(candidate.toLowerCase(Locale.ROOT).replaceAll("\\s+"," ")).find();
    }
    static List<Hit> diversify(List<Hit> ranked){return diversifyDetailed(ranked).hits();}
    static SearchResult diversifyDetailed(List<Hit> ranked){
        var result=new ArrayList<Hit>();var seen=new HashMap<UUID,Integer>();
        var unique=new HashSet<List<String>>();
        int duplicatesSkipped=0,documentLimitSkipped=0;
        for(var hit:ranked){
            if(seen.getOrDefault(hit.id(),0)>=2){documentLimitSkipped++;continue;}
            if(!unique.add(List.of(hit.kind(),hit.text()))){duplicatesSkipped++;continue;}
            result.add(hit);seen.merge(hit.id(),1,Integer::sum);
            if(result.size()==5)break;
        }
        return new SearchResult(List.copyOf(result),ranked.size(),duplicatesSkipped,documentLimitSkipped);
    }
    static double bm25(int tf,int length,double avg){
        if(tf<=0)return 0;
        return tf*2.2/(tf+1.2*(0.25+0.75*length/Math.max(1,avg)));
    }
    static Map<String,Integer> termCounts(String text){
        var counts=new LinkedHashMap<String,Integer>();
        var matcher=WORD.matcher(text.toLowerCase(Locale.ROOT));
        while(matcher.find()){
            String token=matcher.group();
            int[] cp=token.codePoints().toArray();
            if(token.codePoints().allMatch(c->Character.UnicodeScript.of(c)==Character.UnicodeScript.HAN)){
                if(cp.length==1)counts.merge(token,1,Integer::sum);
                else for(int i=0;i<cp.length-1;i++)counts.merge(new String(cp,i,2),1,Integer::sum);
            }else if(token.length()>=2)counts.merge(token,1,Integer::sum);
        }
        return counts;
    }
    static Set<String> terms(String text){
        var result=new LinkedHashSet<String>();
        var matcher=WORD.matcher(text.toLowerCase(Locale.ROOT));
        while(matcher.find()&&result.size()<1024){
            String token=matcher.group();
            if(token.codePoints().allMatch(c->Character.UnicodeScript.of(c)==Character.UnicodeScript.HAN)){
                int[] cps=token.codePoints().toArray();
                if(cps.length==1)result.add(token);
                else for(int i=0;i<cps.length-1&&result.size()<1024;i++)result.add(new String(cps,i,2));
            }else if(token.length()>=2)result.add(token);
        }
        return result;
    }
    static List<String> split(String text){
        var out=new ArrayList<String>();int[] cp=text.codePoints().toArray();
        for(int i=0;i<cp.length;i+=800){
            int end=Math.min(cp.length,i+1000);out.add(new String(cp,i,end-i));
            if(end==cp.length)break;
        }
        return out;
    }
    private static void validateField(String value,int max,String label){
        EvaluationService.validate(value,max,label);
        if(!cn.acx.cognitive.OutputVerification.hasVisibleOutput(value)||cn.acx.cognitive.OutputVerification.hasInvalidEncoding(value))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,label+"包含异常字符或无可见内容");
    }
    static void validateContent(String content){
        EvaluationService.validate(content,16000,"内容");
        if(!cn.acx.cognitive.OutputVerification.hasVisibleOutput(content)||cn.acx.cognitive.OutputVerification.hasInvalidEncoding(content))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"正文包含异常字符或无可见内容");
    }
    private static void checkKind(String kind){
        if(!"KNOWLEDGE".equals(kind)&&!"MEMORY".equals(kind))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"资料类型无效");
    }
}
