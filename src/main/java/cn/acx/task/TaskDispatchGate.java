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
        return Boolean.FALSE.equals(jdbc.queryForObject("SELECT paused FROM acx_task_dispatch_policy WHERE singleton=1 FOR SHARE",Boolean.class));
    }
}
