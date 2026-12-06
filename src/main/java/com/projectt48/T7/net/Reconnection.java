package com.projectt48.T7.net;

import com.projectt48.T7.internal.net.reconnection;

/**
 * The reconnection policy of a stream: when to try again after a loss (2, 4, 8, 16, 32 then 60 s, with a little
 * jitter, {@link #MAX_ATTEMPTS} times, then every {@link #slowRetry()} — a minute unless the host set it — for as long
 * as the stream is wanted), and once more as soon as
 * the device's network comes back. The host opens the stream in {@code attempt}; the policy only says when.
 */
public interface Reconnection {

    /** The attempts of the quick series after a loss; one a minute follows while the stream is wanted. */
    int MAX_ATTEMPTS = reconnection.MAX_ATTEMPTS;

    /** The wait between two tries once the quick series is over, until the host sets its own: one minute. */
    long DEFAULT_SLOW_RETRY_MS = reconnection.SLOW_RETRY_MS;

    /**
     * Sets, for every stream of the application, the wait between two tries once the quick series is over (a setting of
     * the host); the quick series never waits longer. Brought within 10 s and 1 h; returns the wait kept. A change
     * applies from the next try.
     */
    static long slowRetry(long ms) {
        return reconnection.slowRetry(ms);
    }

    /** The wait between two tries once the quick series is over. */
    static long slowRetry() {
        return reconnection.slowRetryMs();
    }

    /** What the device tells about its network: the host watches it (Android's connectivity, for instance). */
    interface NetworkWatch {
        /** A watch that never calls: the policy then only counts on its delays. */
        NetworkWatch NONE = new NetworkWatch() {
            @Override
            public void start(Runnable networkBack) {
            }

            @Override
            public void stop() {
            }
        };

        /** Starts watching: {@code networkBack} is called each time a usable network comes back. */
        void start(Runnable networkBack);

        void stop();
    }

    /**
     * What an established stream follows from.
     *
     * @param afterLoss the stream comes back after a loss (not the first opening)
     * @param restore   the content must be asked again with the stream (a gap was announced)
     */
    record Recovery(boolean afterLoss, boolean restore) {
    }

    /** The policy of one stream; {@code attempt} runs on T7's timer thread. */
    static Reconnection of(Runnable attempt, NetworkWatch watch) {
        return new reconnection(attempt, watch);
    }

    /** The stream is open: the attempts start again from the first delay. */
    Recovery established();

    /** The stream is no longer wanted: nothing is tried any more. */
    void stop();

    /**
     * The user (or the host's service) opened the stream: the count of attempts starts again, a pending one is
     * dropped, and the stream is wanted: a failure before its key is tried again.
     */
    void manualStart();

    /** Opens again now, the stream being wanted ({@code restoreWithStream}: ask the content again). */
    void restart(boolean restoreWithStream);

    /** The stream was lost: the next attempt is scheduled. False when nobody wants the stream (stopped). */
    boolean lost(boolean restoreWithStream);

    /** The server refused for now (full Temple): tried again later like a loss. */
    void refusedForNow(boolean restoreWithStream);

    /** The server is away for {@code retryAfterMs} (Eclipse): the next attempt waits that long, at most 60 s. */
    void serverAway(long retryAfterMs, boolean restoreWithStream);

    /** True only for the first caller after a loss: the loss is announced once. */
    boolean claimAnnouncement();

    /** The host could not try (its service refused): the quick series ends, one try a minute and the network follow. */
    void giveUp();

    /** The device's network came back: one attempt soon, the count starting again. */
    void networkBack();

    /** The attempts made since the last opening. */
    int attempts();
}
