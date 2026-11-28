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
    public record Item(UUID id,String kind,String title,String source,String content) {}
    public record Summary(UUID id,String kind,String title,String source,int chars,String createdAt) {}
    public record Hit(UUID id,String kind,String title,String source,int chunk,String text,double score) {}
    private final JdbcTemplate jdbc;
    private static final Pattern WORD=Pattern.compile("[a-z0-9_]+|[\\p{IsHan}]+");
    public ContextStore(JdbcTemplate jdbc){this.jdbc=jdbc;}

    public List<Summary> list(String kind){
        checkKind(kind);
        return jdbc.query("SELECT id,kind,title,source,char_length(content),created_at FROM acx_context_items WHERE kind=? ORDER BY created_at DESC",
            (rs,n)->new Summary(rs.getObject(1,UUID.class),rs.getString(2),rs.getString(3),rs.getString(4),rs.getInt(5),rs.getString(6)),kind);
    }
    public Item get(UUID id){
        return jdbc.query("SELECT id,kind,title,source,content FROM acx_context_items WHERE id=?",
            (rs,n)->new Item(rs.getObject(1,UUID.class),rs.getString(2),rs.getString(3),rs.getString(4),rs.getString(5)),id)
            .stream().findFirst().orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"资料不存在"));
    }
    @Transactional
    public synchronized Item create(Create input){
        if(input==null)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"缺少资料");
        checkKind(input.kind());
        EvaluationService.validate(input.title(),120,"标题");
        EvaluationService.validate(input.source(),300,"来源");
        EvaluationService.validate(input.content(),16000,"内容");
        // Single-instance preview; cap storage to bound in-process retrieval.
        jdbc.execute("LOCK TABLE acx_context_items IN SHARE ROW EXCLUSIVE MODE");
        Long count=jdbc.queryForObject("SELECT count(*) FROM acx_context_items",Long.class);
        if(count!=null&&count>=100)throw new ResponseStatusException(HttpStatus.CONFLICT,"当前版本最多保存 100 条资料");
        UUID id=UUID.randomUUID();
        String text=input.content().strip();
        jdbc.update("INSERT INTO acx_context_items(id,kind,title,source,content) VALUES (?,?,?,?,?)",
            id,input.kind(),input.title().strip(),input.source().strip(),text);
        var chunks=split(text);
        for(int i=0;i<chunks.size();i++)jdbc.update("INSERT INTO acx_context_chunks(item_id,chunk_index,content) VALUES (?,?,?)",id,i,chunks.get(i));
        return get(id);
    }
    @Transactional
    public void delete(UUID id){
        if(jdbc.update("DELETE FROM acx_context_items WHERE id=?",id)==0)
            throw new ResponseStatusException(HttpStatus.NOT_FOUND,"资料不存在");
    }
    public List<Hit> search(String query,boolean knowledge,boolean memory){
        EvaluationService.validate(query,16000,"检索问题");
        if(!knowledge&&!memory)return List.of();
        var terms=terms(query);
        if(terms.isEmpty())return List.of();
        List<Hit> hits=jdbc.query("""
            SELECT i.id,i.kind,i.title,i.source,c.chunk_index,c.content
            FROM acx_context_items i JOIN acx_context_chunks c ON i.id=c.item_id
            WHERE (i.kind='KNOWLEDGE' AND ?) OR (i.kind='MEMORY' AND ?)
            """,(rs,n)->new Hit(rs.getObject(1,UUID.class),rs.getString(2),rs.getString(3),rs.getString(4),rs.getInt(5),rs.getString(6),0),knowledge,memory);
        // Corpus-based IDF-weighted lexical overlap; no external embedding call.
        var frequencies=new HashMap<String,Integer>();
        var indexed=new ArrayList<Set<String>>();
        for(var hit:hits){
            var t=terms(hit.title()+" "+hit.text());indexed.add(t);
            for(String word:terms)if(t.contains(word))frequencies.merge(word,1,Integer::sum);
        }
        var ranked=new ArrayList<Hit>();
        for(int i=0;i<hits.size();i++){
            var hit=hits.get(i); double score=0;
            for(String word:terms)if(indexed.get(i).contains(word))score+=Math.log(1.0+(hits.size()+1.0)/(frequencies.get(word)+1.0));
            if(score>0)ranked.add(new Hit(hit.id(),hit.kind(),hit.title(),hit.source(),hit.chunk(),hit.text(),score));
        }
        ranked.sort(Comparator.comparingDouble(Hit::score).reversed().thenComparing(Hit::id).thenComparingInt(Hit::chunk));
        var result=new ArrayList<Hit>();var seen=new HashMap<UUID,Integer>();
        for(var hit:ranked){
            if(seen.getOrDefault(hit.id(),0)>=2)continue;
            result.add(hit);seen.merge(hit.id(),1,Integer::sum);
            if(result.size()==5)break;
        }
        return List.copyOf(result);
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
    private static void checkKind(String kind){
        if(!"KNOWLEDGE".equals(kind)&&!"MEMORY".equals(kind))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"资料类型无效");
    }
}
