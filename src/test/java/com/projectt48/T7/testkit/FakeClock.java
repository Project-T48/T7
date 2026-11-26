package com.projectt48.T7.testkit;

import com.projectt48.T7.host.Clock;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * A simulated {@link Clock} for the scenarios of the client state: time moves only when the test says so, and the
 * timers due run in their order, on the test's thread.
 */
public final class FakeClock implements Clock {

    private final class Timer implements Scheduled {
        final long due;
        final long order;
        final Runnable task;
        boolean cancelled;

        Timer(long due, long order, Runnable task) {
            this.due = due;
            this.order = order;
            this.task = task;
        }

        @Override
        public void cancel() {
            synchronized (FakeClock.this) {
                cancelled = true;
                timers.remove(this);
            }
        }
    }

    private final List<Timer> timers = new ArrayList<>();
    private long now;
    private long created;

    public FakeClock(long start) {
        this.now = start;
    }

    @Override
    public synchronized long now() {
        return now;
    }

    @Override
    public synchronized Scheduled schedule(Runnable task, long delayMs) {
        final Timer timer = new Timer(now + Math.max(0, delayMs), created++, task);
        timers.add(timer);
        return timer;
    }

    /** Moves the time forward and runs every timer due, in order; a timer scheduled meanwhile runs if it is due too. */
    public void advance(long ms) {
        final long target;
        synchronized (this) {
            target = now + ms;
        }
        while (true) {
            final Timer next;
            synchronized (this) {
                next = timers.stream()
                        .filter(t -> t.due <= target)
                        .min(Comparator.comparingLong((Timer t) -> t.due).thenComparingLong(t -> t.order))
                        .orElse(null);
                if (next == null) {
                    now = target;
                    return;
                }
                timers.remove(next);
                now = Math.max(now, next.due);
            }
            next.task.run();
        }
    }

    /** The timers still waiting. */
    public synchronized int pending() {
        return timers.size();
    }
}
