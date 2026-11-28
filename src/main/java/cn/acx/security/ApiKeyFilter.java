package cn.acx.security;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
public class ApiKeyFilter extends OncePerRequestFilter {
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(ApiKeyFilter.class);
    private final byte[] key;
    public ApiKeyFilter(@Value("${ACX_ADMIN_KEY:}") String key) {
        if (key.length() < 32) throw new IllegalArgumentException("ACX_ADMIN_KEY must contain at least 32 characters");
        this.key = key.getBytes(StandardCharsets.UTF_8);
    }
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
        if (supplied == null || !MessageDigest.isEqual(key, supplied.getBytes(StandardCharsets.UTF_8))) {
            s.setStatus(401);
            s.setContentType("application/json;charset=UTF-8");
            s.getWriter().write("{\"error\":{\"code\":\"UNAUTHORIZED\",\"message\":\"无效的 ACX 管理密钥\"}}");
            return;
        }
        try (var context = org.slf4j.MDC.putCloseable("acxRequestId", requestId);
             var clientContext = org.slf4j.MDC.putCloseable("acxClientRequestId", clientId)) {
            long started = System.nanoTime();
            boolean returned = false;
            log.debug("Authenticated API request started");
            try {
                chain.doFilter(r,s);
                returned = true;
            } finally {
                long elapsed = java.util.concurrent.TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-started);
                // A returned HTTP handler is not proof of successful model execution.
                log.info("API handler returned={} httpStatus={} elapsedMs={}", returned, s.getStatus(), elapsed);
            }
        }
    }
}
