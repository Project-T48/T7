package com.projectt48.T7.internal.host;

import com.projectt48.T7.host.Clock;
import com.projectt48.T7.host.Journal;

import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * The real {@link Clock}, behind {@link Clock#system}: the system time, and one daemon thread ({@code t7Clock}) that
 * runs the timers in order. The same on Android and on a computer.
 */
public final class SystemClock implements Clock, AutoCloseable {

    private static final String TAG = "T7Clock";

    private final ScheduledThreadPoolExecutor executor;
    private final Journal journal;

    public SystemClock(Journal journal) {
        this.journal = journal;
        this.executor = new ScheduledThreadPoolExecutor(1, runnable -> {
            final Thread thread = new Thread(runnable, "t7Clock");
            thread.setDaemon(true);
            return thread;
        });
        // a cancelled timer leaves the queue at once instead of waiting for its time
        executor.setRemoveOnCancelPolicy(true);
    }

    @Override
    public long now() {
        return System.currentTimeMillis();
    }

    @Override
    public Scheduled schedule(Runnable task, long delayMs) {
        final ScheduledFuture<?> future = executor.schedule(() -> run(task), Math.max(0, delayMs), TimeUnit.MILLISECONDS);
        return () -> future.cancel(false);
    }

    private void run(Runnable task) {
        try {
            task.run();
        } catch (RuntimeException failure) {
            // the executor would keep the exception in the future, where nobody reads it
            Journals.error(journal, TAG, "clock: a scheduled task failed", failure);
        }
    }

    /** Stops the thread; the timers not run yet never run. */
    @Override
    public void close() {
        executor.shutdownNow();
    }
}
