package cn.acx.context;

import java.nio.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
public class VectorStore {
    private final JdbcTemplate jdbc;
    public VectorStore(JdbcTemplate jdbc){this.jdbc=jdbc;}
    public record Coverage(long total,long current,long stale){}
    public Coverage coverage(String fingerprint,int dimensions){
        return coverage(fingerprint,dimensions,true);
    }
    public Coverage coverage(String fingerprint,int dimensions,boolean configured){
        // Match the Java whitespace predicate used by documentStatus and buildNext.
        var rows=jdbc.query("""
            SELECT c.content,v.model_fingerprint,v.dimensions
            FROM acx_retrievable_context_items i JOIN acx_context_chunks c ON i.id=c.item_id LEFT JOIN acx_context_vectors v
            ON c.item_id=v.item_id AND c.chunk_index=v.chunk_index
            """,(rs,n)->new Object[]{rs.getString(1),rs.getString(2),rs.getInt(3)});
        long total=0,current=0,stale=0;
        for(var row:rows){
            if(((String)row[0]).isBlank())continue;
            total++;
            if(row[1]==null)continue;
            if(configured&&fingerprint.equals(row[1])&&((Integer)row[2])==dimensions)current++;
            else stale++;
        }
        return new Coverage(total,current,stale);
    }
    public boolean save(UUID id,int chunk,String expectedText,String fingerprint,double[] vector){
        if(!fingerprint.matches("[a-f0-9]{64}"))throw new IllegalArgumentException("Invalid model fingerprint");
        byte[] bytes=encode(vector);
        return jdbc.update("""
            INSERT INTO acx_context_vectors(item_id,chunk_index,model_fingerprint,dimensions,embedding)
            SELECT item_id,chunk_index,?,?,? FROM acx_context_chunks
            WHERE item_id=? AND chunk_index=? AND content=?
            FOR SHARE
            ON CONFLICT(item_id,chunk_index) DO UPDATE SET
              model_fingerprint=EXCLUDED.model_fingerprint,dimensions=EXCLUDED.dimensions,
              embedding=EXCLUDED.embedding,indexed_at=now()
            """,fingerprint,vector.length,bytes,id,chunk,expectedText)==1;
    }
    record Indexed(ContextStore.Hit hit,double[] vector){}
    boolean hasCurrent(String fingerprint,int dimensions,boolean knowledge,boolean memory){
        return Boolean.TRUE.equals(jdbc.queryForObject("""
            SELECT EXISTS(SELECT 1 FROM acx_context_vectors v
            JOIN acx_retrievable_context_items i ON i.id=v.item_id
            WHERE v.model_fingerprint=? AND v.dimensions=?
              AND ((i.kind='KNOWLEDGE' AND ?) OR (i.kind='MEMORY' AND ?)))
            """,Boolean.class,fingerprint,dimensions,knowledge,memory));
    }
    List<Indexed> current(String fingerprint,int dimensions,boolean knowledge,boolean memory){
        return jdbc.query("""
            SELECT i.id,i.kind,i.title,i.source,c.chunk_index,c.content,v.embedding
            FROM acx_context_vectors v JOIN acx_context_chunks c
              ON c.item_id=v.item_id AND c.chunk_index=v.chunk_index
            JOIN acx_retrievable_context_items i ON i.id=c.item_id
            WHERE v.model_fingerprint=? AND v.dimensions=?
              AND ((i.kind='KNOWLEDGE' AND ?) OR (i.kind='MEMORY' AND ?))
            ORDER BY i.id,c.chunk_index
            """,(rs,n)->new Indexed(new ContextStore.Hit(rs.getObject(1,UUID.class),rs.getString(2),rs.getString(3),rs.getString(4),rs.getInt(5),rs.getString(6),0),decode(rs.getBytes(7),dimensions)),fingerprint,dimensions,knowledge,memory);
    }
    static byte[] encode(double[] vector){
        var normalized=VectorRanking.normalize(vector);
        var buf=ByteBuffer.allocate(normalized.length*4).order(ByteOrder.BIG_ENDIAN);
        for(double v:normalized)buf.putFloat((float)v);
        return buf.array();
    }
    static double[] decode(byte[] bytes,int dimensions){
        if(dimensions<1||dimensions>VectorRanking.MAX_DIMENSIONS||bytes.length!=dimensions*4)throw new IllegalArgumentException("Invalid stored embedding");
        var buf=ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN);
        var vector=new double[dimensions];
        for(int i=0;i<dimensions;i++)vector[i]=buf.getFloat();
        return VectorRanking.normalize(vector);
    }
}
