package cn.acx.task;

import cn.acx.cognitive.OutputVerification;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.stereotype.Service;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** No filesystem paths, shell, generated HTML or executable content. */
@Service
public class TaskArtifactStore {
    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    public TaskArtifactStore(JdbcTemplate jdbc,TransactionTemplate tx){this.jdbc=jdbc;this.tx=tx;}
    public record Metadata(UUID taskId,int stepNo,String filename,int bytes,String sha256,String createdAt){}
    public record Download(Metadata metadata,byte[] content){}
    static byte[] encode(String text){
        if(text==null||text.length()>16000||!OutputVerification.hasVisibleOutput(text)||OutputVerification.hasInvalidEncoding(text))
            throw new ResponseStatusException(HttpStatus.CONFLICT,"最终输出不可作为文件交付");
        return text.getBytes(StandardCharsets.UTF_8);
    }
    public static String sha256(byte[] bytes){
        try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));}
        catch(java.security.NoSuchAlgorithmException e){throw new IllegalStateException(e);}
    }
    static void persist(JdbcTemplate jdbc,UUID id,int step,String text){
        byte[] content=encode(text);
        jdbc.update("INSERT INTO acx_task_artifacts(task_id,step_no,content,sha256) VALUES (?,?,?,?)",id,step,content,sha256(content));
    }
    private static Metadata meta(java.sql.ResultSet rs)throws java.sql.SQLException{
        UUID id=rs.getObject(1,UUID.class);
        return new Metadata(id,rs.getInt(2),"acx-result-"+id+".txt",rs.getInt(3),rs.getString(4),rs.getString(5));
    }
    private static final String SELECT="SELECT a.task_id,a.step_no,octet_length(a.content),a.sha256,a.created_at::text";
    private static final String SOURCE=" FROM acx_task_artifacts a JOIN acx_tasks t ON t.id=a.task_id WHERE a.task_id=? AND t.state='COMPLETED'";
    public Metadata metadata(UUID id){
        return jdbc.query(SELECT+SOURCE,(rs,n)->meta(rs),id).stream().findFirst().orElseThrow(TaskArtifactStore::missing);
    }
    public Download read(UUID id){
        var file=jdbc.query(SELECT+",a.content"+SOURCE,(rs,n)->new Download(meta(rs),rs.getBytes(6)),id)
            .stream().findFirst().orElseThrow(TaskArtifactStore::missing);
        if(file.metadata().bytes()!=file.content().length||!sha256(file.content()).equals(file.metadata().sha256()))
            throw new ResponseStatusException(HttpStatus.CONFLICT,"交付文件完整性验证失败");
        return file;
    }
    /** Explicit, idempotent backfill for tasks completed before the artifact table existed. */
    public Metadata ensure(UUID id){
        return tx.execute(status->{
            var tasks=jdbc.queryForList("SELECT state FROM acx_tasks WHERE id=? FOR UPDATE",id);
            if(tasks.isEmpty())throw missing();
            if(!"COMPLETED".equals(tasks.getFirst().get("state")))throw new ResponseStatusException(HttpStatus.CONFLICT,"仅已完成任务可生成交付文件");
            if(Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM acx_task_artifacts WHERE task_id=?)",Boolean.class,id)))return metadata(id);
            var steps=jdbc.queryForList("SELECT step_no,state,output FROM acx_task_steps WHERE task_id=? ORDER BY step_no DESC",id);
            if(steps.isEmpty()||steps.stream().anyMatch(s->!"DONE".equals(s.get("state"))))
                throw new ResponseStatusException(HttpStatus.CONFLICT,"任务检查点不完整");
            var last=steps.getFirst();persist(jdbc,id,(Integer)last.get("step_no"),(String)last.get("output"));
            return metadata(id);
        });
    }
    private static ResponseStatusException missing(){return new ResponseStatusException(HttpStatus.NOT_FOUND,"交付文件或任务不存在");}
}
