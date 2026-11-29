package cn.acx.context;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

@Service
public class VectorIndexService {
    private final JdbcTemplate jdbc;
    private final EmbeddingGateway gateway;
    private final VectorStore store;
    private final java.util.concurrent.Semaphore indexSlot=new java.util.concurrent.Semaphore(1);
    public VectorIndexService(JdbcTemplate jdbc,EmbeddingGateway gateway,VectorStore store){this.jdbc=jdbc;this.gateway=gateway;this.store=store;}
    public record Status(boolean configured,long total,long current,long stale,long missing,boolean building){}
    public record Chunk(UUID id,int chunk,String text){}
    public Status status(){
        var config=gateway.status();
        var c=store.coverage(gateway.fingerprint(),config.dimensions(),config.configured());
        return new Status(config.configured(),c.total(),c.current(),c.stale(),c.total()-c.current()-c.stale(),indexSlot.availablePermits()==0);
    }
    public record DocumentStatus(UUID id,long total,long current,long stale,long missing,long blank){}
    public DocumentStatus documentStatus(UUID id){
        if(!Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM acx_context_items WHERE id=?)",Boolean.class,id)))
            throw new ResponseStatusException(HttpStatus.NOT_FOUND,"资料不存在");
        var config=gateway.status();
        var chunks=jdbc.query("""
            SELECT c.content,v.model_fingerprint,v.dimensions
            FROM acx_context_chunks c LEFT JOIN acx_context_vectors v
            ON c.item_id=v.item_id AND c.chunk_index=v.chunk_index
            WHERE c.item_id=? ORDER BY c.chunk_index
            """,(rs,n)->new Object[]{rs.getString(1),rs.getString(2),rs.getInt(3)},id);
        long current=0,stale=0,missing=0,blank=0;
        String fingerprint=gateway.fingerprint();
        for(var row:chunks){
            if(((String)row[0]).isBlank()){blank++;continue;}
            if(row[1]==null)missing++;
            else if(config.configured()&&fingerprint.equals(row[1])&&((Integer)row[2])==config.dimensions())current++;
            else stale++;
        }
        return new DocumentStatus(id,chunks.size(),current,stale,missing,blank);
    }
    public record BuildResult(UUID id,int chunk,boolean indexed,Status status){}
    public BuildResult buildNext(UUID id,boolean consent){
        if(!consent)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"必须确认向量化将向所配置模型发送文档片段");
        if(id==null)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"请选择资料");
        var config=gateway.status();
        if(!config.configured())throw new ResponseStatusException(HttpStatus.CONFLICT,"尚未配置向量模型");
        if(!indexSlot.tryAcquire())throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,"索引正在构建");
        try{
            String fingerprint=gateway.fingerprint();
            var next=jdbc.query("""
                SELECT c.item_id,c.chunk_index,c.content FROM acx_retrievable_context_items i JOIN acx_context_chunks c ON i.id=c.item_id
                LEFT JOIN acx_context_vectors v ON c.item_id=v.item_id AND c.chunk_index=v.chunk_index
                WHERE c.item_id=? AND (v.item_id IS NULL OR v.model_fingerprint<>? OR v.dimensions<>?)
                  ORDER BY c.chunk_index
                """,(rs,n)->new Chunk(rs.getObject(1,UUID.class),rs.getInt(2),rs.getString(3)),id,fingerprint,config.dimensions());
            next=next.stream().filter(c->!c.text().isBlank()).toList();
            if(next.isEmpty()){
                if(!Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM acx_context_items WHERE id=?)",Boolean.class,id)))throw new ResponseStatusException(HttpStatus.NOT_FOUND,"资料不存在");
                if(!Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM acx_retrievable_context_items WHERE id=?)",Boolean.class,id)))throw new ResponseStatusException(HttpStatus.CONFLICT,"记忆已停用或到期，不构建新向量索引");
                return new BuildResult(id,-1,false,status());
            }
            var chunk=next.getFirst();
            if(chunk.text().isBlank())throw new ResponseStatusException(HttpStatus.CONFLICT,"片段为空白，无法向量化");
            double[] vector=gateway.embed(chunk.text());
            if(!store.save(id,chunk.chunk(),chunk.text(),fingerprint,vector))throw new ResponseStatusException(HttpStatus.CONFLICT,"资料已变更或删除，索引未保存");
            return new BuildResult(id,chunk.chunk(),true,status());
        }finally{indexSlot.release();}
    }
}
