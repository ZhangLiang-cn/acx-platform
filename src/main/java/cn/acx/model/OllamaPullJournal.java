package cn.acx.model;

import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** Durable intent and terminal evidence; no automatic replay of upstream requests. */
@Repository
public class OllamaPullJournal {
    private final JdbcTemplate jdbc;
    public OllamaPullJournal(JdbcTemplate jdbc){this.jdbc=jdbc;}
    public void create(UUID owner,OllamaService.PullView view){
        jdbc.update("INSERT INTO acx_ollama_pulls(id,owner,model,state) VALUES(?,?,?,'QUEUED')",
            UUID.fromString(view.id()),owner,view.model());
    }
    public void finish(UUID owner,OllamaService.PullView view){
        if(!Set.of("SUCCEEDED","FAILED").contains(view.state()))throw new IllegalArgumentException("Terminal state required");
        int changed=jdbc.update("UPDATE acx_ollama_pulls SET state=?,error=?,updated_at=now() WHERE id=? AND owner=? AND state='QUEUED'",
            view.state(),view.error(),UUID.fromString(view.id()),owner);
        if(changed!=1)throw new IllegalStateException("Download journal ownership or state changed");
    }
    private static final String SELECT="SELECT id,model,state,error,updated_at FROM acx_ollama_pulls";
    public List<OllamaService.PullView> recent(){return jdbc.query(SELECT+" ORDER BY created_at DESC,id DESC LIMIT 30",this::map);}
    public Optional<OllamaService.PullView> find(String id){
        UUID uuid;
        try{uuid=UUID.fromString(id);}catch(IllegalArgumentException e){return Optional.empty();}
        return jdbc.query(SELECT+" WHERE id=?",this::map,uuid).stream().findFirst();
    }
    private OllamaService.PullView map(java.sql.ResultSet rs,int row) throws java.sql.SQLException {
        String state=rs.getString("state");
        boolean uncertain="QUEUED".equals(state);
        return new OllamaService.PullView(rs.getString("id"),rs.getString("model"),uncertain?"INTERRUPTED":state,
            uncertain?"状态待核实":"SUCCEEDED".equals(state)?"下载完成":"下载失败",0,0,
            uncertain?"未记录终态，请核对本地模型库后再操作。":rs.getString("error"),
            rs.getObject("updated_at",java.time.OffsetDateTime.class).toInstant().toString());
    }
}
