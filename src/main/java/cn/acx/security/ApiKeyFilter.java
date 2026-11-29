package cn.acx.security;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
public class ApiKeyFilter extends OncePerRequestFilter {
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(ApiKeyFilter.class);
    private final ApiAccessPolicy access;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private org.springframework.jdbc.core.JdbcTemplate traceJdbc;

    private void rejectClaim(HttpServletResponse response, int status, String code, String message) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write("{\"error\":{\"code\":\"" + code + "\",\"message\":\"" + message + "\"}}");
    }

    private boolean startTrace(String requestId, String clientId, String operation) {
        if (traceJdbc == null) return false;
        try {
            traceJdbc.update("INSERT INTO acx_request_traces(request_id,client_request_id,operation) VALUES (?,?,?)", java.util.UUID.fromString(requestId), "none".equals(clientId) ? null : java.util.UUID.fromString(clientId), operation);
            return true;
        } catch (org.springframework.dao.DataAccessException e) {
            log.warn("Request trace start unavailable: {}", e.getClass().getSimpleName());
            return false;
        }
    }
    private void finishTrace(String requestId, boolean returned, int status, long elapsed) {
        try {
            traceJdbc.update("UPDATE acx_request_traces SET state=?,http_status=?,elapsed_ms=?,finished_at=now() WHERE request_id=? AND state='RUNNING'", returned ? "RETURNED" : "INTERRUPTED", status, elapsed, java.util.UUID.fromString(requestId));
        } catch (org.springframework.dao.DataAccessException e) {
            log.warn("Request trace finish unavailable: {}", e.getClass().getSimpleName());
        }
    }
    public ApiKeyFilter(ApiAccessPolicy access) { this.access=access; }
    @Override protected boolean shouldNotFilter(HttpServletRequest r) {
        String path = r.getServletPath();
        return !(path.startsWith("/api/") || path.startsWith("/v1/"));
    }
    @Override protected void doFilterInternal(HttpServletRequest r, HttpServletResponse s, FilterChain chain) throws ServletException, IOException {
        String requestId = java.util.UUID.randomUUID().toString();
        String clientId = r.getHeader("X-ACX-Client-Request-Id");
        if (clientId == null || !clientId.matches("(?i)[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")) clientId = "none";
        s.setHeader("X-ACX-Request-Id", requestId);
        s.setHeader("Cache-Control", "no-store");
        String supplied = r.getHeader("X-ACX-Key");
        String bearer = r.getHeader("Authorization");
        if (supplied == null && bearer != null && bearer.startsWith("Bearer ")) supplied = bearer.substring(7);
        var role=access.authenticate(supplied);
        if (role==ApiAccessPolicy.Role.NONE) {
            s.setStatus(401);
            s.setContentType("application/json;charset=UTF-8");
            s.getWriter().write("{\"error\":{\"code\":\"UNAUTHORIZED\",\"message\":\"无效的 ACX 管理密钥\"}}");
            return;
        }
        if(role==ApiAccessPolicy.Role.MONITOR&&!access.permitsMonitor(r.getMethod(),r.getServletPath(),r.getRequestURI(),r.getContextPath())){
            rejectClaim(s,403,"FORBIDDEN","只读监控密钥无权访问该操作");return;
        }
        try (var context = org.slf4j.MDC.putCloseable("acxRequestId", requestId);
             var clientContext = org.slf4j.MDC.putCloseable("acxClientRequestId", clientId)) {
            long started = System.nanoTime();
            boolean returned = false;
            String operation = switch (r.getServletPath()) {
                case "/api/v1/chat" -> "CHAT";
                case "/api/v1/chat/stream" -> "CHAT_STREAM";
                case "/api/v1/acx/chat" -> "ENHANCED_CHAT";
                case "/api/v1/cognitive-evolution/proposals" -> "EVOLUTION_PROPOSAL";
                case "/api/v1/cognitive-comparisons", "/api/v1/capability-comparison" -> "COGNITIVE_COMPARISON";
                case "/v1/chat/completions" -> "COMPAT_CHAT";
                default -> null;
            };
            boolean inference = operation != null && "POST".equals(r.getMethod());
            // Explicit opt-in: correlation IDs alone must not change existing retry semantics.
            if (inference && "true".equalsIgnoreCase(r.getHeader("X-ACX-Deduplicate"))) {
                if ("none".equals(clientId)) {
                    rejectClaim(s, 400, "INVALID_REQUEST_ID", "重复执行防护需要有效的客户端请求编号");
                    return;
                }
                try {
                    if (traceJdbc == null) {
                        rejectClaim(s, 503, "CLAIM_UNAVAILABLE", "执行声明服务暂不可用，未发起推理");
                        return;
                    }
                    int claimed = traceJdbc.update("INSERT INTO acx_inference_claims(client_request_id,operation,request_id) VALUES (?,?,?) ON CONFLICT (client_request_id,operation) DO NOTHING",
                        java.util.UUID.fromString(clientId), operation, java.util.UUID.fromString(requestId));
                    if (claimed == 0) {
                        rejectClaim(s, 409, "DUPLICATE_REQUEST", "该编号已被声明执行，请查询历史记录，不要直接重复提交");
                        return;
                    }
                } catch (org.springframework.dao.DataAccessException e) {
                    log.warn("Execution claim unavailable: {}", e.getClass().getSimpleName());
                    rejectClaim(s, 503, "CLAIM_UNAVAILABLE", "无法确认执行声明，未发起推理");
                    return;
                }
            }
            boolean traced = inference && startTrace(requestId, clientId, operation);
            log.debug("Authenticated API request started");
            try {
                chain.doFilter(r,s);
                returned = true;
            } finally {
                long elapsed = java.util.concurrent.TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-started);
                if (traced) finishTrace(requestId, returned, s.getStatus(), elapsed);
                // A returned HTTP handler is not proof of successful model execution.
                log.info("API handler returned={} httpStatus={} elapsedMs={}", returned, s.getStatus(), elapsed);
            }
        }
    }
}
