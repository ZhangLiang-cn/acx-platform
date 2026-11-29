package cn.acx.task;

import cn.acx.security.VersionedPausePolicy;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** Pause new claims without altering checkpoints or already leased nodes. */
@Service
public class TaskDispatchGate extends VersionedPausePolicy {
    public TaskDispatchGate(JdbcTemplate jdbc,TransactionTemplate tx){super(jdbc,tx,Scope.TASK);}
    static boolean canClaim(JdbcTemplate jdbc){
        // Called inside the claim transaction; the shared row lock serializes against policy updates.
        return canClaim(jdbc,Scope.TASK);
    }
}
