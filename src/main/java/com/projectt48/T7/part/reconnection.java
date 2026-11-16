/*
 *
 */
package com.projectt48.T7.part;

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
 * ne reviennent pas ensemble), et les tentatives sont bornées : au-delà de {@link #MAX_ATTEMPTS} il n'y a plus de
 * minuteur. Seul un retour du réseau ({@link #networkBack()}, que l'hôte signale par {@link networkWatch}) remet
 * alors le compte à zéro et réessaie.
 *
 * <p>Une fermeture voulue ({@link #stop()}) ou un flux qui ne s'est jamais établi n'est jamais relancé : on ne
 * reconnecte que ce qui marchait. La session, elle, est l'affaire du flux : une tentative contre une session que
 * le serveur a perdue la rouvre d'abord avec le jeton de renouvellement ({@code stream.connect}).
 *
 * <p>Venue de T8 ({@code streamReconnector}), sans rien d'Android : le minuteur et la surveillance du réseau sont
 * fournis, ce qui la rend testable sans attendre.
 */
public final class reconnection {

    /** Les délais entre deux tentatives, en millisecondes : le dernier se répète. */
    static final long[] DELAYS_MS = {2_000, 4_000, 8_000, 16_000, 32_000, 60_000};

    /** Le nombre de tentatives à minuteur, après quoi seul un retour du réseau relance. */
    public static final int MAX_ATTEMPTS = 8;

    /** Le répit laissé au réseau qui revient, le temps que la résolution des noms soit prête. */
    static final long NETWORK_BACK_DELAY_MS = 1_500;

    /**
     * Comment l'hôte signale le retour du réseau. Surveillé seulement pendant une perte : {@link #start} quand le
     * flux tombe, {@link #stop} quand il revient ou qu'on ne le veut plus.
     */
    public interface networkWatch {
        /** Ne rien surveiller : seuls les minuteurs relancent. */
        networkWatch NONE = new networkWatch() {
            @Override
            public void start(Runnable networkBack) {
            }

            @Override
            public void stop() {
            }
        };

        /**
         * Commence à surveiller. {@code networkBack} est à appeler quand un réseau revient après avoir été perdu,
         * ou qu'un autre réseau remplace le précédent (Wi-Fi vers 4G) — pas pour le réseau déjà là au départ.
         */
        void start(Runnable networkBack);

        void stop();
    }

    /** Ce qui programme une tentative : un exécuteur planifié en production, un faux réglable dans les tests. */
    public interface scheduler {
        /** Programme {@code task} dans {@code delayMs} ; rend de quoi l'annuler. */
        Runnable schedule(Runnable task, long delayMs);
    }

    /**
     * Ce qu'il faut remettre en place quand le flux revient.
     *
     * @param afterLoss vrai si ce flux fait suite à une perte (et non à une première ouverture)
     * @param restore   vrai si l'hôte avait demandé, au moment de la perte, que quelque chose revienne avec le flux
     *                  (sur T8 : la bulle de conversation)
     */
    public record recovery(boolean afterLoss, boolean restore) {
    }

    private final Runnable attempt;
    private final networkWatch watch;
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
     * @param watch   la surveillance du réseau de l'hôte, ou {@link networkWatch#NONE}
     */
    public reconnection(Runnable attempt, networkWatch watch) {
        this(attempt, watch, daemonScheduler(), base -> ThreadLocalRandom.current().nextLong(base / 5 + 1));
    }

    /** Pour les tests : minuteur et gigue fournis. */
    reconnection(Runnable attempt, networkWatch watch, scheduler timer, LongUnaryOperator jitter) {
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
    public recovery established() {
        synchronized (lock) {
            final recovery recovery = new recovery(lostBefore, restore);
            wanted = true;
            resetLocked();
            return recovery;
        }
    }

    /** Le flux a été fermé exprès, ou ne doit plus l'être : plus aucune tentative. */
    public void stop() {
        synchronized (lock) {
            wanted = false;
            resetLocked();
        }
    }

    /**
     * Une relance demandée par l'utilisateur ou par l'écran : le compte des tentatives repart de zéro et un
     * minuteur en attente est abandonné — la connexion en cours le remplace.
     */
    public void manualStart() {
        synchronized (lock) {
            attempts = 0;
            cancelPendingLocked();
        }
    }

    /** Relance tout de suite, quel que soit l'état du flux : la perte n'est pas annoncée, on la veut. */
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
     * @return faux si le flux n'a pas à être relancé — il n'a jamais marché, ou on l'a fermé exprès —, et que
     * l'appelant doit donc traiter la perte comme définitive
     */
    public boolean lost(boolean restoreWithStream) {
        synchronized (lock) {
            if (!wanted) return false;

            lostBefore = true;
            restore |= restoreWithStream;
            if (!watching) {
                watching = true;
                watch.start(this::networkBack);
            }
            if (attempts < MAX_ATTEMPTS) scheduleLocked(nextDelayMs());
            return true;
        }
    }

    /**
     * HiF refused the stream for now ({@code capacity}: full, or overloaded): it is retried on the timer like a loss,
     * even when it never opened — the user did want it, the server only asked to wait.
     *
     * @param restoreWithStream vrai si quelque chose doit revenir avec le flux
     */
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
    public boolean claimAnnouncement() {
        synchronized (lock) {
            if (announced) return false;
            announced = true;
            return true;
        }
    }

    /**
     * Abandonne les minuteurs : la relance est impossible pour l'instant (sur Android, l'application n'a plus le
     * droit de démarrer son service au premier plan). Un retour du réseau réessaiera.
     */
    public void giveUp() {
        synchronized (lock) {
            attempts = MAX_ATTEMPTS;
            cancelPendingLocked();
        }
    }

    /** Le réseau est revenu : la série repart du début, après un court répit. */
    public void networkBack() {
        synchronized (lock) {
            if (!wanted) return;
            attempts = 0;
            scheduleLocked(NETWORK_BACK_DELAY_MS);
        }
    }

    /** Le nombre de tentatives programmées depuis la dernière remise à zéro. */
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
        final long base = DELAYS_MS[Math.min(attempts, DELAYS_MS.length - 1)];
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
