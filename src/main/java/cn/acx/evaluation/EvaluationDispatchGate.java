package cn.acx.evaluation;

import cn.acx.security.VersionedPausePolicy;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** Pause new evaluation claims, independently of task and MCP execution. */
@Service
public class EvaluationDispatchGate extends VersionedPausePolicy {
    public EvaluationDispatchGate(JdbcTemplate jdbc,TransactionTemplate tx){super(jdbc,tx,Scope.EVALUATION);}
    static boolean canClaim(JdbcTemplate jdbc){return canClaim(jdbc,Scope.EVALUATION);}
}
