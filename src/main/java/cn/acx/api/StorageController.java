package cn.acx.api;

import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

/** Read-only storage inventory, no paths, credentials or document content. */
@RestController
@RequestMapping("/api/v1/storage")
public class StorageController {
    private final JdbcTemplate jdbc;
    public StorageController(JdbcTemplate jdbc){this.jdbc=jdbc;}
    public record Group(String name,long bytes){}
    public record Snapshot(long databaseBytes,List<Group> groups,String asOf){}
    @GetMapping("/overview")
    public Snapshot overview(){
        var groups=jdbc.query("""
            WITH inventory(group_name,table_name) AS (VALUES
                ('TASKS','acx_tasks'),('TASKS','acx_task_steps'),('TASKS','acx_task_events'),('TASKS','acx_task_artifacts'),
                ('CONTEXT','acx_context_items'),('CONTEXT','acx_context_chunks'),('CONTEXT','acx_context_revisions'),('CONTEXT','acx_context_vectors'),
                ('EVALUATION','acx_eval_runs'),('EVALUATION','acx_eval_results'),('EVALUATION','acx_eval_batches'),('EVALUATION','acx_eval_batch_items'),('EVALUATION','acx_budget_trial_runs'),
                ('AUDIT','acx_request_traces'),('AUDIT','acx_inference_claims'),('AUDIT','acx_tool_runs'),('AUDIT','acx_inference_archives'))
            SELECT group_name,sum(pg_total_relation_size(to_regclass(table_name)))::bigint
            FROM inventory GROUP BY group_name ORDER BY group_name
            """,(rs,n)->new Group(rs.getString(1),rs.getLong(2)));
        Long size=jdbc.queryForObject("SELECT pg_database_size(current_database())",Long.class);
        return new Snapshot(size,List.copyOf(groups),java.time.Instant.now().toString());
    }
}
