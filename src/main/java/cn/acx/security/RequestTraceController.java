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
}
