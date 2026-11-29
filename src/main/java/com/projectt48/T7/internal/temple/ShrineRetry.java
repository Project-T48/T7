package com.projectt48.T7.internal.temple;

import com.projectt48.T7.host.Clock;
import com.projectt48.T7.net.Reconnection;
import com.projectt48.T7.temple.Temples;
import org.jspecify.annotations.Nullable;

import java.util.function.BooleanSupplier;

/**
 * The reconnection of a Shrine's stream, as T8's {@code InstanceStreams} did it: one attempt {@link Temples#RETRY_MS}
 * after each end, for as long as the stream is wanted; a Temple under maintenance is tried again when it says, within
 * {@link Temples#AWAY_MIN_MS} and {@link Temples#RETRY_MS}. It never gives up and does not watch the network: the
 * Sanctuary's policy (T7's {@link Reconnection#of}) is for the stream the person waits on.
 */
final class ShrineRetry implements Reconnection {

    private final Clock clock;
    private final Runnable attempt;
    private final BooleanSupplier wanted;
    private final Object lock = new Object();
    private Clock.@Nullable Scheduled next;
    private int attempts;

    /**
     * @param wanted whether the stream is still wanted; asked at each end and before each attempt
     */
    ShrineRetry(Clock clock, Runnable attempt, BooleanSupplier wanted) {
        this.clock = clock;
        this.attempt = attempt;
        this.wanted = wanted;
    }

    @Override
    public Recovery established() {
        synchronized (lock) {
            cancel();
            final boolean afterLoss = attempts > 0;
            attempts = 0;
            return new Recovery(afterLoss, false);
        }
    }

    @Override
    public void stop() {
        synchronized (lock) {
            cancel();
        }
    }

    @Override
    public void manualStart() {
        synchronized (lock) {
            cancel();
            attempts = 0;
        }
    }

    @Override
    public void restart(boolean restoreWithStream) {
        schedule(0);
    }

    @Override
    public boolean lost(boolean restoreWithStream) {
        if (!wanted.getAsBoolean()) {
            stop();
            return false;
        }
        schedule(Temples.RETRY_MS);
        return true;
    }

    @Override
    public void refusedForNow(boolean restoreWithStream) {
        lost(restoreWithStream);
    }

    @Override
    public void serverAway(long retryAfterMs, boolean restoreWithStream) {
        if (!wanted.getAsBoolean()) {
            stop();
            return;
        }
        schedule(Math.max(Temples.AWAY_MIN_MS, Math.min(Temples.RETRY_MS, retryAfterMs)));
    }

    /** Each end of a Shrine's stream is told to its host: it forgets the keys and the groups of that stream. */
    @Override
    public boolean claimAnnouncement() {
        return true;
    }

    @Override
    public void giveUp() {
        stop();
    }

    @Override
    public void networkBack() {
        // a Shrine's stream follows its own delay only
    }

    @Override
    public int attempts() {
        synchronized (lock) {
            return attempts;
        }
    }

    /** One attempt pending at most: a newer end replaces the one already scheduled. */
    private void schedule(long delayMs) {
        synchronized (lock) {
            cancel();
            attempts++;
            next = clock.schedule(() -> {
                synchronized (lock) {
                    next = null;
                }
                if (wanted.getAsBoolean()) attempt.run();
            }, delayMs);
        }
    }

    private void cancel() {
        if (next != null) {
            next.cancel();
            next = null;
        }
    }
}
