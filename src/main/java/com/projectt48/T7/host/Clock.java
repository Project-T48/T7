package com.projectt48.T7.host;

import com.projectt48.T7.internal.host.SystemClock;

/**
 * The time and the timers of the client state (HiF T8-VERS-T7.md, phase 0): the automatic closing of the stream, the
 * resending of a group registration, the keep-alive of the Murmur, the expiry of the Herald inbox…
 *
 * <p>{@link #system} is the real one, the same on Android and on a computer: a host needs nothing of its own. Tests
 * use a simulated clock moved forward by hand, so a scenario of several minutes runs in a few milliseconds and always
 * the same way.
 */
public interface Clock {

    /** A task given to {@link #schedule}, which can still be cancelled. */
    @FunctionalInterface
    interface Scheduled {

        /** Cancels the task if it has not run yet; does nothing otherwise. */
        void cancel();
    }

    /** The current time, in milliseconds since 1970 (UTC). */
    long now();

    /**
     * Runs {@code task} once, after {@code delayMs} milliseconds, on a thread of the clock (never the host's display
     * thread). A task that throws is journaled and does not stop the next ones.
     */
    Scheduled schedule(Runnable task, long delayMs);

    /** The real clock: the system time, and one daemon thread that runs the timers in order. */
    static Clock system(Journal journal) {
        return new SystemClock(journal);
    }
}
