package cn.acx.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/** Two non-overlapping service credentials. Monitoring is deny-by-default, not user RBAC. */
@Service
public class ApiAccessPolicy {
    public enum Role { ADMIN, MONITOR, NONE }
    private final byte[] admin,monitor;
    private static final Set<String> MONITOR_PATHS=Set.of(
        "/api/v1/model-runtime",
        "/api/v1/model-runtime/local",
        "/api/v1/model-runtime/counters",
        "/api/v1/tasks/queue-summary",
        "/api/v1/tools/history/summary",
        "/api/v1/request-traces/summary",
        "/api/v1/request-traces/trend",
        "/api/v1/request-traces/by-operation",
        "/api/v1/storage/overview",
        "/api/v1/cognitive-evolution/overview"
    );
    public ApiAccessPolicy(@Value("${ACX_ADMIN_KEY:}") String admin,@Value("${ACX_MONITOR_KEY:}") String monitor){
        if(admin==null||admin.length()<32)throw new IllegalArgumentException("ACX_ADMIN_KEY must contain at least 32 characters");
        this.admin=admin.getBytes(StandardCharsets.UTF_8);
        if(monitor==null||monitor.isEmpty()){this.monitor=null;return;}
        if(monitor.length()<32||MessageDigest.isEqual(this.admin,monitor.getBytes(StandardCharsets.UTF_8)))
            throw new IllegalArgumentException("ACX_MONITOR_KEY must be distinct and contain at least 32 characters");
        this.monitor=monitor.getBytes(StandardCharsets.UTF_8);
    }
    public Role authenticate(String supplied){
        if(supplied==null)return Role.NONE;
        var bytes=supplied.getBytes(StandardCharsets.UTF_8);
        if(MessageDigest.isEqual(admin,bytes))return Role.ADMIN;
        return monitor!=null&&MessageDigest.isEqual(monitor,bytes)?Role.MONITOR:Role.NONE;
    }
    public boolean monitorConfigured(){return monitor!=null;}
    public List<String> monitorPaths(){return MONITOR_PATHS.stream().sorted().toList();}
    public boolean permitsMonitor(String method,String servletPath,String requestUri,String contextPath){
        // Exact GET and canonical raw URI only. No aliases, suffixes, path parameters or encoded paths.
        return "GET".equals(method)&&MONITOR_PATHS.contains(servletPath)
            &&(contextPath+servletPath).equals(requestUri);
    }
}
