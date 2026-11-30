package cn.acx.task;

import java.time.Instant;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WorkerSchedulingConfigurationTest {
    @Test
    void blockedWorkerDoesNotStarveOtherWorker() throws InterruptedException {
        var scheduler = new WorkerSchedulingConfiguration().taskScheduler();
        var firstStarted = new CountDownLatch(1);
        var releaseFirst = new CountDownLatch(1);
        var secondRan = new CountDownLatch(1);
        var thirdRan = new CountDownLatch(1);
        scheduler.initialize();
        try {
            scheduler.schedule(() -> {
                firstStarted.countDown();
                try {
                    releaseFirst.await();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }, Instant.now());
            assertTrue(firstStarted.await(5, TimeUnit.SECONDS), "first worker did not start");
            scheduler.schedule(secondRan::countDown, Instant.now());
            assertTrue(secondRan.await(5, TimeUnit.SECONDS), "blocked worker starved the other worker");
            scheduler.schedule(thirdRan::countDown, Instant.now());
            assertTrue(thirdRan.await(5, TimeUnit.SECONDS));
        } finally {
            releaseFirst.countDown();
            scheduler.destroy();
        }
    }
}
