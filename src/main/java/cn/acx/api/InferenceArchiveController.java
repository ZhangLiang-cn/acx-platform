package cn.acx.api;

import java.util.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

/** Explicit administrator-saved text archives, not trusted benchmark measurements. */
@RestController
@RequestMapping("/api/v1/inference-archives")
public class InferenceArchiveController {
    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final byte[] adminKey;
    public InferenceArchiveController(JdbcTemplate jdbc, PlatformTransactionManager manager,
        @Value("${ACX_ADMIN_KEY:}") String key) {
        this.jdbc=jdbc;this.tx=new TransactionTemplate(manager);this.adminKey=key.getBytes(StandardCharsets.UTF_8);
    }
    public record Save(String modelId,String mode,String prompt,String content,Long tokens,Long latencyMs){}
    public record Summary(UUID id,String createdAt,String modelId,String mode,String preview,Long tokens,Long latencyMs){}
    public record Archive(UUID id,String createdAt,String modelId,String mode,String prompt,String content,Long tokens,Long latencyMs){}
    private void authorize(String supplied){
        if(adminKey.length<32||supplied==null||!MessageDigest.isEqual(adminKey,supplied.getBytes(StandardCharsets.UTF_8)))
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,"管理密钥无效");
    }
    @GetMapping public Object list(@RequestHeader(value="X-ACX-Key",required=false) String key,
        @RequestParam(defaultValue="0") int offset,@RequestParam(defaultValue="20") int limit){
        authorize(key);
        if(offset<0||offset>1000||limit<1||limit>50)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"分页参数不合法");
        return jdbc.query("SELECT id,created_at,model_id,mode,left(prompt,160),tokens,latency_ms FROM acx_inference_archives ORDER BY created_at DESC,id DESC LIMIT ? OFFSET ?",
            (rs,n)->new Summary(rs.getObject(1,UUID.class),rs.getString(2),rs.getString(3),rs.getString(4),rs.getString(5),rs.getObject(6,Long.class),rs.getObject(7,Long.class)),limit,offset);
    }
    public record SearchPage(List<Summary> records,long total){}
    @GetMapping("/search") public SearchPage search(
        @RequestHeader(value="X-ACX-Key",required=false) String key,
        @RequestParam(defaultValue="") String q,
        @RequestParam(defaultValue="ALL") String mode,
        @RequestParam(defaultValue="") String modelId,
        @RequestParam(defaultValue="0") int offset,
        @RequestParam(defaultValue="20") int limit){
        authorize(key);
        if(q==null||q.length()>200||modelId==null||modelId.length()>200||mode==null||!Set.of("ALL","direct","enhanced").contains(mode)
            ||offset<0||offset>1000||limit<1||limit>50)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"归档检索参数不合法");
        String term=q.strip(), model=modelId.strip();
        String where=" WHERE (? = 'ALL' OR mode = ?) AND (? = '' OR model_id = ?) AND (? = '' OR strpos(lower(prompt),lower(?)) > 0 OR strpos(lower(response_text),lower(?)) > 0 OR strpos(lower(model_id),lower(?)) > 0)";
        Long total=jdbc.queryForObject("SELECT count(*) FROM acx_inference_archives"+where,Long.class,mode,mode,model,model,term,term,term,term);
        var rows=jdbc.query("SELECT id,created_at,model_id,mode,left(prompt,160),tokens,latency_ms FROM acx_inference_archives"+where+" ORDER BY created_at DESC,id DESC LIMIT ? OFFSET ?",
            (rs,n)->new Summary(rs.getObject(1,UUID.class),rs.getString(2),rs.getString(3),rs.getString(4),rs.getString(5),rs.getObject(6,Long.class),rs.getObject(7,Long.class)),
            mode,mode,model,model,term,term,term,term,limit,offset);
        return new SearchPage(rows,total==null?0:total);
    }
    private Archive read(UUID id){
        return jdbc.query("SELECT id,created_at,model_id,mode,prompt,response_text,tokens,latency_ms FROM acx_inference_archives WHERE id=?",
            (rs,n)->new Archive(rs.getObject(1,UUID.class),rs.getString(2),rs.getString(3),rs.getString(4),rs.getString(5),rs.getString(6),rs.getObject(7,Long.class),rs.getObject(8,Long.class)),id)
            .stream().findFirst().orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"归档不存在"));
    }
    @GetMapping("/{id}") public Object detail(@RequestHeader(value="X-ACX-Key",required=false) String key,@PathVariable UUID id){
        authorize(key);return read(id);
    }
    @PostMapping public Object save(@RequestHeader(value="X-ACX-Key",required=false) String key,@RequestBody Save input){
        authorize(key);
        if(input==null||input.modelId()==null||input.modelId().isBlank()||input.modelId().length()>200||
            !("direct".equals(input.mode())||"enhanced".equals(input.mode()))||
            input.prompt()==null||input.prompt().isBlank()||input.prompt().length()>16000||
            input.content()==null||input.content().length()>131072||
            (input.tokens()!=null&&input.tokens()<0)||(input.latencyMs()!=null&&input.latencyMs()<0))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"归档内容或用量参数不合法");
        return tx.execute(status->{
            jdbc.execute("LOCK TABLE acx_inference_archives IN SHARE ROW EXCLUSIVE MODE");
            Long count=jdbc.queryForObject("SELECT count(*) FROM acx_inference_archives",Long.class);
            if(count!=null&&count>=1000)throw new ResponseStatusException(HttpStatus.CONFLICT,"归档已达1000条上限，请先清理");
            UUID id=UUID.randomUUID();
            jdbc.update("INSERT INTO acx_inference_archives(id,model_id,mode,prompt,response_text,tokens,latency_ms) VALUES (?,?,?,?,?,?,?)",
                id,input.modelId(),input.mode(),input.prompt(),input.content(),input.tokens(),input.latencyMs());
            return read(id);
        });
    }
    @PostMapping("/{id}/delete") public Object delete(@RequestHeader(value="X-ACX-Key",required=false) String key,@PathVariable UUID id){
        authorize(key);
        if(jdbc.update("DELETE FROM acx_inference_archives WHERE id=?",id)==0)
            throw new ResponseStatusException(HttpStatus.NOT_FOUND,"归档不存在");
        return Map.of("deleted",true);
    }
}
