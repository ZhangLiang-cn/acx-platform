package cn.acx.task;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

/** Allow task execution and batch evaluation to progress independently.
 * Two task lanes plus one evaluation lane; database leases remain authoritative.
 */
@Configuration(proxyBeanMethods = false)
public class WorkerSchedulingConfiguration {
    @Bean
    public ThreadPoolTaskScheduler taskScheduler() {
        var scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(3);
        scheduler.setThreadNamePrefix("acx-worker-");
        scheduler.setRemoveOnCancelPolicy(true);
        return scheduler;
    }
}
