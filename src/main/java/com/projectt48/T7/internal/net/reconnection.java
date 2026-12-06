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
 * Le rythme des tentatives de reconnexion du flux temps réel, une fois qu'un flux qui marchait est perdu.
 *
 * <p>Cette classe ne sait pas se connecter : elle décide <em>quand</em> l'hôte doit essayer, et l'hôte fait la
 * tentative ({@code attempt}) — sur Android elle peut demander de relancer un service, ce que T7 ne connaît pas.
 * Les délais doublent (2, 4, 8, 16, 32 puis 60 s, avec une gigue de 20 % pour que les appareils coupés ensemble
 * ne reviennent pas ensemble) pendant {@link #MAX_ATTEMPTS} tentatives ; après cette série rapide, une tentative
 * toutes les {@link #slowRetryMs()} ms (une minute tant que l'hôte n'a rien choisi), tant que le flux est voulu. Un retour du réseau ({@link #networkBack()}, que
 * l'hôte signale par {@link NetworkWatch}) remet le compte à zéro et réessaie.
 *
 * <p>Bug of 2026-12-06 (owner: « lorsque le système se met en dysfonctionnel aucun mécanisme n'existe hormis le fait
 * de couper puis redémarrer le service »): the series stopped after {@link #MAX_ATTEMPTS} tries, and a stream that had
 * never received its key was never tried again; only the button or a change of network brought it back. Now the
 * stream the host asked for ({@link #manualStart()}) is wanted from that moment, and the tries never run out while it
 * is.
 *
 * <p>Une fermeture voulue ({@link #stop()}) n'est jamais relancée. La session, elle, est l'affaire du flux : une
 * tentative contre une session que le serveur a perdue la rouvre d'abord avec le jeton de renouvellement
 * ({@code stream.connect}).
 *
 * <p>Venue de T8 ({@code streamReconnector}), sans rien d'Android : le minuteur et la surveillance du réseau sont
 * fournis, ce qui la rend testable sans attendre.
 */
public final class reconnection implements Reconnection {

    /** Les délais entre deux tentatives, en millisecondes : le dernier se répète. */
    static final long[] DELAYS_MS = {2_000, 4_000, 8_000, 16_000, 32_000, 60_000};

    /** Le nombre de tentatives de la série rapide, après quoi une tentative a lieu toutes les {@link #SLOW_RETRY_MS}. */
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

    /** Le répit laissé au réseau qui revient, le temps que la résolution des noms soit prête. */
    static final long NETWORK_BACK_DELAY_MS = 1_500;

    /** Ce qui programme une tentative : un exécuteur planifié en production, un faux réglable dans les tests. */
    public interface scheduler {
        /** Programme {@code task} dans {@code delayMs} ; rend de quoi l'annuler. */
        Runnable schedule(Runnable task, long delayMs);
    }

    private final Runnable attempt;
    private final NetworkWatch watch;
    private final scheduler timer;
    private final LongUnaryOperator jitter;
    private final Object lock = new Object();

    /** Vrai depuis qu'un flux s'est établi et tant que personne ne l'a fermé exprès. */
    private boolean wanted = false;
    /** Vrai quand la perte a déjà été annoncée : les échecs des tentatives qui suivent restent muets. */
    private boolean announced = false;
    /** Vrai si un flux a été perdu depuis la dernière ouverture réussie. */
    private boolean lostBefore = false;
    /** Vrai si l'hôte a demandé une remise en place avec le flux. */
    private boolean restore = false;
    private boolean watching = false;
    private int attempts = 0;
    private @Nullable Runnable pending;
    /**
     * Le billet de la tentative programmée : une tâche du minuteur ne tente que si elle porte encore ce billet. Une
     * tâche déjà partie quand on l'annule (l'annulation n'arrête pas ce qui tourne) ou qu'on la remplace s'arrête
     * donc d'elle-même ; elle effaçait aussi la tâche qui la remplaçait, que plus rien ne pouvait annuler, et qui
     * rouvrait plus tard un flux pourtant rétabli.
     */
    private @Nullable Object ticket;

    /**
     * @param attempt ce que fait une tentative : rouvrir le flux. Appelée sur le fil du minuteur.
     * @param watch   la surveillance du réseau de l'hôte, ou {@link NetworkWatch#NONE}
     */
    public reconnection(Runnable attempt, NetworkWatch watch) {
        this(attempt, watch, daemonScheduler(), base -> ThreadLocalRandom.current().nextLong(base / 5 + 1));
    }

    /** Pour les tests : minuteur et gigue fournis. */
    reconnection(Runnable attempt, NetworkWatch watch, scheduler timer, LongUnaryOperator jitter) {
        this.attempt = attempt;
        this.watch = watch;
        this.timer = timer;
        this.jitter = jitter;
    }

    /**
     * Le flux est établi (la clé privée de session est arrivée) : on le veut ouvert, et les tentatives repartent
     * de zéro.
     *
     * @return ce qu'il y a à remettre en place si ce flux fait suite à une perte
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

    /** Le flux a été fermé exprès, ou ne doit plus l'être : plus aucune tentative. */
    @Override
    public void stop() {
        synchronized (lock) {
            wanted = false;
            resetLocked();
        }
    }

    /**
     * Une relance demandée par l'utilisateur ou par l'écran : le compte des tentatives repart de zéro et un
     * minuteur en attente est abandonné — la connexion en cours le remplace. The stream is wanted from now on: if it
     * fails before its key, it is tried again (bug of 2026-12-06: it was a final failure, « rien ne la reprend »).
     */
    @Override
    public void manualStart() {
        synchronized (lock) {
            wanted = true;
            attempts = 0;
            cancelPendingLocked();
        }
    }

    /** Relance tout de suite, quel que soit l'état du flux : la perte n'est pas annoncée, on la veut. */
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
     * Le flux est perdu pour une raison qui peut passer : programme la tentative suivante, et surveille le retour
     * du réseau.
     *
     * @param restoreWithStream vrai si quelque chose doit revenir avec le flux
     * @return faux si le flux n'a pas à être relancé — personne ne l'a demandé, ou on l'a fermé exprès —, et que
     * l'appelant doit donc traiter la perte comme définitive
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
     * @param restoreWithStream vrai si quelque chose doit revenir avec le flux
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
     * @param restoreWithStream vrai si quelque chose doit revenir avec le flux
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
     * Vrai la première fois que la perte d'une série est annoncée à l'utilisateur : les tentatives qui échouent
     * ensuite ne rejouent ni son ni écran d'erreur.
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
     * Abandonne la série rapide : la relance est impossible pour l'instant (sur Android, l'application n'a plus le
     * droit de démarrer son service au premier plan depuis l'arrière-plan). Une tentative a lieu dans
     * {@link #SLOW_RETRY_MS} — l'application revenue au premier plan peut alors le démarrer — et un retour du réseau
     * réessaie aussi (bug of 2026-12-06: only the network brought it back).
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

    /** Le réseau est revenu : la série repart du début, après un court répit. */
    @Override
    public void networkBack() {
        synchronized (lock) {
            if (!wanted) return;
            attempts = 0;
            scheduleLocked(NETWORK_BACK_DELAY_MS);
        }
    }

    /** Le nombre de tentatives programmées depuis la dernière remise à zéro. */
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
            // annulée ou remplacée pendant qu'elle partait : la tentative en place n'est pas la sienne
            if (ticket != mine) return;
            ticket = null;
            pending = null;
            if (!wanted) return;
        }
        try {
            attempt.run();
        } catch (RuntimeException e) {
            // une tentative qui échoue sans même ouvrir le flux n'appellera pas onError : la suivante se
            // programme ici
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
