/*
 *
 */
package com.projectt48.T7.internal.net;

import com.projectt48.T7.net.Reconnection;
import org.jspecify.annotations.Nullable;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.function.LongUnaryOperator;

/**
 * The rhythm of the reconnection attempts of the real-time stream, once a stream that worked is lost.
 *
 * <p>This class cannot connect: it decides <em>when</em> the host must try, and the host makes the attempt ({@code
 * attempt}) — on Android it may require restarting a service, which T7 does not know. The delays double (2, 4, 8, 16,
 * 32 then 60 s, with a jitter of 20 % so that devices cut off together do not come back together) for {@link
 * #MAX_ATTEMPTS} attempts; after this quick series, one attempt every {@link #slowRetryMs()} ms (one minute as long
 * as the host has chosen nothing), as long as the stream is wanted. A return of the network ({@link #networkBack()},
 * which the host reports through {@link NetworkWatch}) resets the count and tries again.
 *
 * <p>Bug of 2026-12-06 (owner: « lorsque le système se met en dysfonctionnel aucun mécanisme n'existe hormis le fait
 * de couper puis redémarrer le service »): the series stopped after {@link #MAX_ATTEMPTS} tries, and a stream that
 * had never received its key was never tried again; only the button or a change of network brought it back. Now the
 * stream the host asked for ({@link #manualStart()}) is wanted from that moment, and the tries never run out while it
 * is.
 *
 * <p>An intended closing ({@link #stop()}) is never restarted. The session, for its part, is the stream's business:
 * an attempt against a session the server has lost first reopens it with the renewal token ({@code stream.connect}).
 *
 * <p>It came from T8 ({@code streamReconnector}), without anything of Android: the timer and the network watch are
 * supplied, which makes it testable without waiting.
 */
public final class reconnection implements Reconnection {

    /** The delays between two attempts, in milliseconds: the last one repeats. */
    static final long[] DELAYS_MS = {2_000, 4_000, 8_000, 16_000, 32_000, 60_000};

    /** The number of attempts of the quick series, after which an attempt takes place every {@link #SLOW_RETRY_MS}. */
    public static final int MAX_ATTEMPTS = 8;

    /**
     * The wait between two tries once the quick series is over, or once the host could not try (bug of 2026-12-06),
     * until the host sets its own ({@link #slowRetry(long)}).
     */
    public static final long SLOW_RETRY_MS = 60_000;

    /** The shortest and the longest wait the host may set between two tries. */
    public static final long MIN_SLOW_RETRY_MS = 10_000;
    public static final long MAX_SLOW_RETRY_MS = 3_600_000;

    /**
     * The wait the host chose (owner, 2026-12-06: « rajouter dans les settings le temps de tentative de reconnexion au
     * websocket »): one for the whole application, read at each try, so a change applies from the next one.
     */
    private static volatile long slowRetryMs = SLOW_RETRY_MS;

    /** Sets the wait between two tries once the quick series is over, brought within its bounds; returns it. */
    public static long slowRetry(long ms) {
        slowRetryMs = Math.max(MIN_SLOW_RETRY_MS, Math.min(MAX_SLOW_RETRY_MS, ms));
        return slowRetryMs;
    }

    /** The wait between two tries once the quick series is over. */
    public static long slowRetryMs() {
        return slowRetryMs;
    }

    /** The respite left to the network coming back, for the time name resolution needs to be ready. */
    static final long NETWORK_BACK_DELAY_MS = 1_500;

    /** What schedules an attempt: a scheduled executor in production, an adjustable fake in the tests. */
    public interface scheduler {
        /** Schedules {@code task} in {@code delayMs}; returns what cancels it. */
        Runnable schedule(Runnable task, long delayMs);
    }

    private final Runnable attempt;
    private final NetworkWatch watch;
    private final scheduler timer;
    private final LongUnaryOperator jitter;
    private final Object lock = new Object();

    /** True since a stream was established and as long as no one has closed it on purpose. */
    private boolean wanted = false;
    /** True when the loss has already been announced: the failures of the following attempts stay silent. */
    private boolean announced = false;
    /** True if a stream has been lost since the last successful opening. */
    private boolean lostBefore = false;
    /** True if the host asked for something to be put back in place with the stream. */
    private boolean restore = false;
    private boolean watching = false;
    private int attempts = 0;
    private @Nullable Runnable pending;
    /**
     * The ticket of the scheduled attempt: a timer task only attempts if it still carries this ticket. A task already
     * started when it is cancelled (cancelling does not stop what is running) or replaced therefore stops by itself;
     * it also used to erase the task that replaced it, which nothing could cancel any more, and which later reopened
     * a stream that had nevertheless been restored.
     */
    private @Nullable Object ticket;

    /**
     * @param attempt what an attempt does: reopen the stream. Called on the timer's thread.
     * @param watch   the host's network watch, or {@link NetworkWatch#NONE}
     */
    public reconnection(Runnable attempt, NetworkWatch watch) {
        this(attempt, watch, daemonScheduler(), base -> ThreadLocalRandom.current().nextLong(base / 5 + 1));
    }

    /** For the tests: timer and jitter supplied. */
    reconnection(Runnable attempt, NetworkWatch watch, scheduler timer, LongUnaryOperator jitter) {
        this.attempt = attempt;
        this.watch = watch;
        this.timer = timer;
        this.jitter = jitter;
    }

    /**
     * The stream is established (the session's private key has arrived): it is wanted open, and the attempts start
     * again from zero.
     *
     * @return what there is to put back in place if this stream follows a loss
     */
    @Override
    public Recovery established() {
        synchronized (lock) {
            final Recovery recovery = new Recovery(lostBefore, restore);
            wanted = true;
            resetLocked();
            return recovery;
        }
    }

    /** The stream was closed on purpose, or must no longer be open: no more attempts. */
    @Override
    public void stop() {
        synchronized (lock) {
            wanted = false;
            resetLocked();
        }
    }

    /**
     * A restart requested by the user or by the screen: the count of attempts starts again from zero and a pending
     * timer is abandoned — the connection in progress replaces it. The stream is wanted from now on: if it fails
     * before its key, it is tried again (bug of 2026-12-06: it was a final failure, « rien ne la reprend »).
     */
    @Override
    public void manualStart() {
        synchronized (lock) {
            wanted = true;
            attempts = 0;
            cancelPendingLocked();
        }
    }

    /** Restarts at once, whatever the stream's state: the loss is not announced, it is wanted. */
    @Override
    public void restart(boolean restoreWithStream) {
        synchronized (lock) {
            wanted = true;
            announced = true;
            lostBefore = true;
            restore |= restoreWithStream;
            attempts = 0;
            scheduleLocked(0);
        }
    }

    /**
     * The stream is lost for a reason that may pass: schedules the next attempt, and watches for the return of the
     * network.
     *
     * @param restoreWithStream true if something must come back with the stream
     * @return false if the stream does not have to be restarted — no one asked for it, or it was closed on purpose —,
     *         and the caller must therefore treat the loss as definitive
     */
    @Override
    public boolean lost(boolean restoreWithStream) {
        synchronized (lock) {
            if (!wanted) return false;

            lostBefore = true;
            restore |= restoreWithStream;
            if (!watching) {
                watching = true;
                watch.start(this::networkBack);
            }
            // after the quick series, one try a minute for as long as the stream is wanted (bug of 2026-12-06)
            scheduleLocked(attempts < MAX_ATTEMPTS ? nextDelayMs() : slowDelayMs());
            return true;
        }
    }

    /**
     * HiF refused the stream for now ({@code capacity}: full, or overloaded): it is retried on the timer like a loss,
     * even when it never opened — the user did want it, the server only asked to wait.
     *
     * @param restoreWithStream true if something must come back with the stream
     */
    @Override
    public void refusedForNow(boolean restoreWithStream) {
        synchronized (lock) {
            wanted = true;
            lost(restoreWithStream);
        }
    }

    /** The longest wait between two tries while the server is under maintenance. */
    public static final long SERVER_AWAY_MAX_MS = 60_000;

    /**
     * HiF closed the stream for its maintenance (HiF APRES-TESTS.md §13): tried again on the timer, every minute at
     * most, for as long as it lasts — a maintenance may last hours, far longer than the ordinary series of tries,
     * which would give up after {@link #MAX_ATTEMPTS}.
     *
     * @param retryAfterMs      what the server said about calling again, 0 when it did not say
     * @param restoreWithStream true if something must come back with the stream
     */
    @Override
    public void serverAway(long retryAfterMs, boolean restoreWithStream) {
        synchronized (lock) {
            wanted = true;
            lostBefore = true;
            restore |= restoreWithStream;
            if (!watching) {
                watching = true;
                watch.start(this::networkBack);
            }
            scheduleLocked(retryAfterMs <= 0 ? SERVER_AWAY_MAX_MS : Math.min(SERVER_AWAY_MAX_MS, retryAfterMs));
            // the series never runs out while the server is away: the next loss starts it again
            attempts = 0;
        }
    }

    /**
     * True the first time the loss of a series is announced to the user: the attempts that then fail replay neither
     * sound nor error screen.
     */
    @Override
    public boolean claimAnnouncement() {
        synchronized (lock) {
            if (announced) return false;
            announced = true;
            return true;
        }
    }

    /**
     * Abandons the quick series: restarting is impossible for now (on Android, the application is no longer allowed
     * to start its foreground service from the background). An attempt takes place in {@link #SLOW_RETRY_MS} — the
     * application, back in the foreground, may then start it — and a return of the network tries again too (bug of
     * 2026-12-06: only the network brought it back).
     */
    @Override
    public void giveUp() {
        synchronized (lock) {
            attempts = MAX_ATTEMPTS;
            if (wanted) {
                scheduleLocked(slowDelayMs());
            } else {
                cancelPendingLocked();
            }
        }
    }

    /** The network is back: the series starts again from the beginning, after a short respite. */
    @Override
    public void networkBack() {
        synchronized (lock) {
            if (!wanted) return;
            attempts = 0;
            scheduleLocked(NETWORK_BACK_DELAY_MS);
        }
    }

    /** The number of attempts scheduled since the last reset. */
    @Override
    public int attempts() {
        synchronized (lock) {
            return attempts;
        }
    }

    // =====================================================================
    // Interne
    // =====================================================================

    private void resetLocked() {
        announced = false;
        lostBefore = false;
        restore = false;
        attempts = 0;
        cancelPendingLocked();
        if (watching) {
            watching = false;
            watch.stop();
        }
    }

    private long nextDelayMs() {
        // the quick series never waits longer than the wait the host chose
        final long base = Math.min(DELAYS_MS[Math.min(attempts, DELAYS_MS.length - 1)], slowRetryMs);
        return base + jitter.applyAsLong(base);
    }

    private long slowDelayMs() {
        final long base = slowRetryMs;
        return base + jitter.applyAsLong(base);
    }

    private void scheduleLocked(long delayMs) {
        cancelPendingLocked();
        attempts++;
        final Object mine = new Object();
        ticket = mine;
        pending = timer.schedule(() -> fire(mine), delayMs);
    }

    private void cancelPendingLocked() {
        ticket = null;
        if (pending != null) {
            pending.run();
            pending = null;
        }
    }

    private void fire(Object mine) {
        synchronized (lock) {
            // cancelled or replaced while it was starting: the attempt in place is not its own
            if (ticket != mine) return;
            ticket = null;
            pending = null;
            if (!wanted) return;
        }
        try {
            attempt.run();
        } catch (RuntimeException e) {
            // an attempt that fails without even opening the stream will not call onError: the next one is scheduled
            // here
            lost(false);
        }
    }

    private static scheduler daemonScheduler() {
        final ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor(runnable -> {
            final Thread thread = new Thread(runnable, "t7Reconnect");
            thread.setDaemon(true);
            return thread;
        });
        return (task, delayMs) -> {
            final ScheduledFuture<?> future = executor.schedule(task, delayMs, TimeUnit.MILLISECONDS);
            return () -> future.cancel(false);
        };
    }
}
