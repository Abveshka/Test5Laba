package ru.habr.hibernate.example;

import lombok.extern.slf4j.Slf4j;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

@Slf4j
public class SyncScheduler {
    private final Runnable task;
    private final long period;
    private final TimeUnit unit;
    private final ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor();

    public SyncScheduler(Runnable task, long period, TimeUnit unit) {
        this.task = task;
        this.period = period;
        this.unit = unit;
    }

    public void start() {
        executor.scheduleWithFixedDelay(this::runSafely, 0, period, unit);
    }

    public void stop(long timeout, TimeUnit timeoutUnit) {
        executor.shutdown();
        try {
            if (!executor.awaitTermination(timeout, timeoutUnit)) {
                executor.shutdownNow();
            }
        } catch (InterruptedException e) {
            executor.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    public void stop() {
        stop(0, TimeUnit.SECONDS);
    }

    private void runSafely() {
        try {
            task.run();
        } catch (Exception e) {
            log.error("Необработанная ошибка в задаче, расписание продолжает работу", e);
        }
    }
}