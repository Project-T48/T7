package com.projectt48.T7.net;

import com.projectt48.T7.internal.net.reconnection;

/**
 * The reconnection policy of a stream: when to try again after a loss (2, 4, 8, 16, 32 then 60 s, with a little
 * jitter, at most {@link #MAX_ATTEMPTS} times), and once more as soon as the device's network comes back. The host
 * opens the stream in {@code attempt}; the policy only says when.
 */
public interface Reconnection {

    /** Attempts after a loss before only a return of the network brings a new one. */
    int MAX_ATTEMPTS = reconnection.MAX_ATTEMPTS;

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

    /** The user opened the stream by hand: the count of attempts starts again, a pending one is dropped. */
    void manualStart();

    /** Opens again now, the stream being wanted ({@code restoreWithStream}: ask the content again). */
    void restart(boolean restoreWithStream);

    /** The stream was lost: the next attempt is scheduled. False when the stream was not wanted. */
    boolean lost(boolean restoreWithStream);

    /** The server refused for now (full Temple): tried again later like a loss. */
    void refusedForNow(boolean restoreWithStream);

    /** The server is away for {@code retryAfterMs} (Eclipse): the next attempt waits that long, at most 60 s. */
    void serverAway(long retryAfterMs, boolean restoreWithStream);

    /** True only for the first caller after a loss: the loss is announced once. */
    boolean claimAnnouncement();

    /** No more attempts on the delays: only a return of the network brings one. */
    void giveUp();

    /** The device's network came back: one attempt soon, the count starting again. */
    void networkBack();

    /** The attempts made since the last opening. */
    int attempts();
}
