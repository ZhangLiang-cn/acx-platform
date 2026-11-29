package cn.acx.task;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

/** Allow task execution and batch evaluation to progress independently.
 * Each fixed-delay worker remains serial; database leases remain authoritative.
 */
@Configuration(proxyBeanMethods = false)
public class WorkerSchedulingConfiguration {
    @Bean
    public ThreadPoolTaskScheduler taskScheduler() {
        var scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(2);
        scheduler.setThreadNamePrefix("acx-worker-");
        scheduler.setRemoveOnCancelPolicy(true);
        return scheduler;
    }
}
