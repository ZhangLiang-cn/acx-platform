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
    @GetMapping("/trend")
    public List<Map<String,Object>> trend(@RequestParam(defaultValue="24") int hours) {
        int window = Math.max(1, Math.min(168, hours));
        return jdbc.queryForList("""
            WITH bounds AS (
                SELECT date_trunc('hour', now(), 'UTC') AS last_hour
            ), buckets AS (
                SELECT generate_series(last_hour - ((? - 1) * interval '1 hour'), last_hour, interval '1 hour') AS bucket
                FROM bounds
            ), totals AS (
                SELECT date_trunc('hour', started_at, 'UTC') AS bucket,
                    count(*) AS total,
                    count(*) FILTER (WHERE state='INTERRUPTED' OR http_status>=400) AS errors,
                    round(avg(elapsed_ms)) AS avg_elapsed_ms
                FROM acx_request_traces
                WHERE started_at >= (SELECT min(bucket) FROM buckets)
                GROUP BY 1
            )
            SELECT b.bucket, coalesce(t.total,0) AS total,
                coalesce(t.errors,0) AS errors, t.avg_elapsed_ms
            FROM buckets b LEFT JOIN totals t ON t.bucket=b.bucket
            ORDER BY b.bucket
            """, window);
    }
    @GetMapping("/by-operation")
    public List<Map<String,Object>> byOperation(@RequestParam(defaultValue="24") int hours) {
        int window = Math.max(1, Math.min(168, hours));
        return jdbc.queryForList("""
            SELECT operation, count(*) AS total,
                count(*) FILTER (WHERE state='RUNNING') AS unfinished,
                count(*) FILTER (WHERE state='INTERRUPTED' OR http_status>=400) AS errors,
                count(elapsed_ms) AS timed_requests,
                round(avg(elapsed_ms)) AS avg_elapsed_ms,
                round(percentile_cont(0.95) WITHIN GROUP (ORDER BY elapsed_ms)) AS p95_elapsed_ms
            FROM acx_request_traces
            WHERE started_at >= now() - (? * interval '1 hour')
            GROUP BY operation ORDER BY total DESC, operation
            """, window);
    }
    @GetMapping("/lookup")
    public List<Map<String,Object>> lookup(@RequestParam UUID id) {
        return jdbc.queryForList("""
            SELECT request_id,client_request_id,operation,state,http_status,elapsed_ms,started_at,finished_at
            FROM acx_request_traces
            WHERE request_id=? OR client_request_id=?
            ORDER BY started_at DESC,request_id DESC LIMIT 200
            """, id, id);
    }
}
