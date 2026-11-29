package cn.acx.task;

import cn.acx.security.VersionedPausePolicy;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** Pause new claims without altering checkpoints or already leased nodes. */
@Service
public class TaskDispatchGate extends VersionedPausePolicy {
    public TaskDispatchGate(JdbcTemplate jdbc,TransactionTemplate tx){super(jdbc,tx,Scope.TASK);}
    static final int GLOBAL_NODE_LIMIT=2;
    static boolean canClaim(JdbcTemplate jdbc){
        // Exclusive transaction row lock serializes claim admission across instances.
        // No model I/O occurs while this lock is held.
        return Boolean.FALSE.equals(jdbc.queryForObject("SELECT paused FROM acx_task_dispatch_policy WHERE singleton=1 FOR UPDATE",Boolean.class));
    }
    static boolean hasCapacity(JdbcTemplate jdbc){
        return jdbc.queryForObject("""
            SELECT count(*) FROM acx_task_steps n JOIN acx_tasks t ON t.id=n.task_id
            WHERE n.state='RUNNING' AND t.state='RUNNING' AND n.lease_id IS NOT NULL AND n.lease_until>clock_timestamp()
            """,Long.class)<GLOBAL_NODE_LIMIT;
    }
}
