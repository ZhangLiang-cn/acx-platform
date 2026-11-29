package cn.acx.mcp;

import cn.acx.security.VersionedPausePolicy;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** MCP suspension never expands the configured allowlist. */
@Service
public class McpRuntimeGate extends VersionedPausePolicy {
    public McpRuntimeGate(JdbcTemplate jdbc,TransactionTemplate tx){super(jdbc,tx,Scope.MCP);}
}
