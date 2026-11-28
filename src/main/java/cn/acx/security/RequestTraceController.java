package cn.acx.security;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/request-traces")
public class RequestTraceController {
    private final JdbcTemplate jdbc;
    public RequestTraceController(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @GetMapping
    public List<Map<String,Object>> list(@RequestParam(defaultValue="50") int limit,
                                         @RequestParam(required=false) UUID clientRequestId) {
        int bounded = Math.max(1, Math.min(200, limit));
        String columns = "SELECT request_id,client_request_id,operation,state,http_status,elapsed_ms,started_at,finished_at FROM acx_request_traces";
        String order = " ORDER BY started_at DESC, request_id DESC LIMIT ?";
        return clientRequestId == null
            ? jdbc.queryForList(columns + order, bounded)
            : jdbc.queryForList(columns + " WHERE client_request_id=?" + order, clientRequestId, bounded);
    }
    @GetMapping("/summary")
    public Map<String,Object> summary(@RequestParam(defaultValue="24") int hours) {
        int window = Math.max(1, Math.min(168, hours));
        Map<String,Object> result = new java.util.LinkedHashMap<>(jdbc.queryForMap("""
            SELECT count(*) AS total,
                count(*) FILTER (WHERE state='RUNNING') AS unfinished,
                count(*) FILTER (WHERE state='RETURNED') AS returned,
                count(*) FILTER (WHERE state='INTERRUPTED') AS interrupted,
                count(*) FILTER (WHERE http_status >= 400) AS http_errors,
                round(avg(elapsed_ms)) AS avg_elapsed_ms
            FROM acx_request_traces
            WHERE started_at >= now() - (? * interval '1 hour')
            """, window));
        result.put("hours", window);
        return result;
    }
}
