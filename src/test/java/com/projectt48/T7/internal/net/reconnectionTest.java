/*
 *
 */
package com.projectt48.T7.internal.net;

import com.projectt48.T7.net.Reconnection;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Le rythme des reconnexions : ce qui marchait ou ce qu'on a demandé, délais qui doublent, puis une tentative par
 * minute, série relancée par le retour du réseau. Le minuteur est un faux : on déclenche les tentatives à la main, sans
 * attendre.
 */
public class reconnectionTest {

    /** Le minuteur : garde les tâches programmées, que le test déclenche. */
    private static final class Timer implements reconnection.scheduler {
        final List<Long> delays = new ArrayList<>();
        Runnable next;
        boolean cancelled;

        @Override
        public Runnable schedule(Runnable task, long delayMs) {
            delays.add(delayMs);
            next = task;
            cancelled = false;
            return () -> {
                if (next == task) {
                    next = null;
                    cancelled = true;
                }
            };
        }

        void fire() {
            final Runnable task = next;
            next = null;
            assertNotNull("aucune tentative programmée", task);
            task.run();
        }

        /** La tâche programmée, sans la déclencher : pour la jouer plus tard, comme un minuteur déjà parti. */
        Runnable take() {
            final Runnable task = next;
            assertNotNull("aucune tentative programmée", task);
            return task;
        }
    }

    private static final class Watch implements Reconnection.NetworkWatch {
        Runnable networkBack;
        int starts;
        int stops;

        @Override
        public void start(Runnable networkBack) {
            this.networkBack = networkBack;
            starts++;
        }

        @Override
        public void stop() {
            stops++;
        }
    }

    private final Timer timer = new Timer();
    private final Watch watch = new Watch();
    private final AtomicInteger attempts = new AtomicInteger();
    private final reconnection policy = new reconnection(attempts::incrementAndGet, watch, timer, base -> 0);

    @Test
    public void uneTentativeDejaPartieQuandOnLaRemplaceNeTentePasEtNEfacePasLaSuivante() {
        policy.established();
        policy.lost(false);
        final Runnable started = timer.take();
        // le réseau revient pendant que le minuteur part : la tentative est remplacée
        watch.networkBack.run();
        final Runnable replacement = timer.take();

        started.run();
        assertEquals(0, attempts.get());

        // le flux revient : la tentative en attente doit pouvoir être annulée
        policy.established();
        assertTrue(timer.cancelled);
        replacement.run();
        assertEquals(0, attempts.get());
    }

    @Test
    public void uneTentativeDejaPartieQuandOnArreteNeTentePas() {
        policy.established();
        policy.lost(false);
        final Runnable started = timer.take();

        policy.established();
        started.run();

        assertEquals(0, attempts.get());
    }

    @Test
    public void unFluxQueNulNADemandeNEstPasRelance() {
        assertFalse(policy.lost(false));

        assertTrue(timer.delays.isEmpty());
        assertEquals(0, watch.starts);
    }

    /** Bug of 2026-12-06: « La connexion au serveur a échoué, et rien ne la reprend ». */
    @Test
    public void aStreamAskedForIsTriedAgainEvenBeforeItsFirstKey() {
        policy.manualStart();

        assertTrue(policy.lost(false));
        assertEquals(List.of(2_000L), timer.delays);
        assertEquals(1, watch.starts);
    }

    @Test
    public void aStreamRefusedForTheCapacityIsRetriedEvenIfItNeverOpened() {
        policy.refusedForNow(false);

        assertEquals(List.of(2_000L), timer.delays);
        assertEquals(1, watch.starts);
        timer.fire();
        assertEquals(1, attempts.get());
        // still full: the next try waits longer
        policy.refusedForNow(false);
        assertEquals(List.of(2_000L, 4_000L), timer.delays);
    }

    @Test
    public void lesDelaisDoublentPuisUneTentativeParMinuteSansFin() {
        policy.established();

        for (int i = 0; i < reconnection.MAX_ATTEMPTS; i++) {
            assertTrue(policy.lost(false));
            timer.fire();
        }
        // bug of 2026-12-06: after the quick series the tries went on only with the network or the button
        for (int i = 0; i < 3; i++) {
            assertTrue(policy.lost(false));
            assertNotNull("after the quick series, one try a minute", timer.next);
            timer.fire();
        }

        assertEquals(List.of(2_000L, 4_000L, 8_000L, 16_000L, 32_000L, 60_000L, 60_000L, 60_000L,
                reconnection.SLOW_RETRY_MS, reconnection.SLOW_RETRY_MS, reconnection.SLOW_RETRY_MS), timer.delays);
        assertEquals(reconnection.MAX_ATTEMPTS + 3, attempts.get());
    }

    /** Owner, 2026-12-06: the wait between two tries is a setting of the host. */
    @Test
    public void theHostSetsTheWaitBetweenTwoTries() {
        try {
            assertEquals(30_000L, reconnection.slowRetry(30_000));
            policy.established();
            for (int i = 0; i < reconnection.MAX_ATTEMPTS + 1; i++) {
                assertTrue(policy.lost(false));
                timer.fire();
            }
            // the quick series never waits longer than the setting, and the slow beat follows it
            assertEquals(List.of(2_000L, 4_000L, 8_000L, 16_000L, 30_000L, 30_000L, 30_000L, 30_000L, 30_000L),
                    timer.delays);
            // brought within its bounds
            assertEquals(reconnection.MIN_SLOW_RETRY_MS, reconnection.slowRetry(1));
            assertEquals(reconnection.MAX_SLOW_RETRY_MS, reconnection.slowRetry(Long.MAX_VALUE));
        } finally {
            reconnection.slowRetry(reconnection.SLOW_RETRY_MS);
        }
    }

    @Test
    public void leRetourDuReseauRelanceLaSerieApresUnCourtRepit() {
        policy.established();
        for (int i = 0; i <= reconnection.MAX_ATTEMPTS; i++) {
            policy.lost(false);
            if (timer.next != null) timer.fire();
        }
        assertEquals(1, watch.starts);

        watch.networkBack.run();

        assertEquals(reconnection.NETWORK_BACK_DELAY_MS, (long) timer.delays.get(timer.delays.size() - 1));
        assertEquals(1, policy.attempts());
        timer.fire();
        policy.lost(false);
        assertEquals(4_000L, (long) timer.delays.get(timer.delays.size() - 1));
    }

    @Test
    public void laSurveillanceDuReseauNeDureQueLeTempsDeLaPerte() {
        policy.established();
        policy.lost(false);
        policy.lost(false);
        assertEquals(1, watch.starts);

        final Reconnection.Recovery recovery = policy.established();

        assertEquals(1, watch.stops);
        assertTrue(recovery.afterLoss());
        assertNull("le minuteur en attente est abandonné", timer.next);
    }

    @Test
    public void uneFermetureVoulueAbandonneLaTentativeEtNeRelancePlus() {
        policy.established();
        policy.lost(false);
        final Runnable pending = timer.next;

        policy.stop();
        assertTrue(timer.cancelled);
        pending.run();

        assertEquals(0, attempts.get());
        assertFalse(policy.lost(false));
        assertEquals(1, watch.stops);
    }

    @Test
    public void ceQuiDoitRevenirAvecLeFluxEstRenduALaReprise() {
        policy.established();
        policy.lost(true);
        policy.lost(false);

        final Reconnection.Recovery recovery = policy.established();
        assertTrue(recovery.afterLoss());
        assertTrue(recovery.restore());

        // une première ouverture n'a rien à remettre en place
        final Reconnection.Recovery fresh = new reconnection(() -> { }, watch, timer, base -> 0).established();
        assertFalse(fresh.afterLoss());
        assertFalse(fresh.restore());
    }

    @Test
    public void laPerteNEstAnnonceeQuUneFoisParSerie() {
        policy.established();
        policy.lost(false);
        assertTrue(policy.claimAnnouncement());
        assertFalse(policy.claimAnnouncement());

        policy.established();
        policy.lost(false);
        assertTrue(policy.claimAnnouncement());
    }

    @Test
    public void uneTentativeQuiLeveProgrammeLaSuivante() {
        final reconnection failing = new reconnection(() -> {
            throw new IllegalStateException("service refusé");
        }, watch, timer, base -> 0);
        failing.established();
        failing.lost(false);

        timer.fire();

        assertEquals(List.of(2_000L, 4_000L), timer.delays);
    }

    @Test
    public void abandonnerPasseAUneTentativeParMinuteEtGardeLeRetourDuReseau() {
        policy.established();
        policy.lost(false);

        // the host could not try (its service refused in the background): in a minute it may be in front
        policy.giveUp();
        assertEquals(reconnection.SLOW_RETRY_MS, (long) timer.delays.get(timer.delays.size() - 1));
        policy.lost(false);
        assertEquals(reconnection.SLOW_RETRY_MS, (long) timer.delays.get(timer.delays.size() - 1));

        watch.networkBack.run();
        assertEquals(reconnection.NETWORK_BACK_DELAY_MS, (long) timer.delays.get(timer.delays.size() - 1));
    }

    @Test
    public void abandonnerUnFluxQueNulNeVeutNeProgrammeRien() {
        policy.giveUp();

        assertNull(timer.next);
        assertTrue(timer.delays.isEmpty());
    }

    @Test
    public void uneRelanceImmediateNeSAnnoncePas() {
        policy.restart(true);

        assertEquals(0L, (long) timer.delays.get(0));
        assertFalse(policy.claimAnnouncement());
        timer.fire();
        assertEquals(1, attempts.get());
        assertTrue(policy.established().restore());
    }

    @Test
    public void laGigueSAjouteAuDelai() {
        final reconnection jittered = new reconnection(() -> { }, watch, timer, base -> base / 5);
        jittered.established();
        jittered.lost(false);

        assertEquals(2_400L, (long) timer.delays.get(0));
    }
    @Test
    public void aServerUnderMaintenanceIsRetriedEveryMinuteAtMostWithoutEverGivingUp() {
        policy.serverAway(30 * 60_000L, true);
        assertEquals("never longer than a minute", List.of(reconnection.SERVER_AWAY_MAX_MS), timer.delays);
        assertEquals(1, watch.starts);

        for (int i = 0; i < reconnection.MAX_ATTEMPTS + 3; i++) {
            timer.fire();
            policy.serverAway(0, false);
        }
        assertNotNull("still trying after more than the usual number of attempts", timer.next);
        assertEquals(reconnection.MAX_ATTEMPTS + 3, attempts.get());

        policy.serverAway(20_000L, false);
        assertEquals("sooner when the server says so", 20_000L, (long) timer.delays.get(timer.delays.size() - 1));
        assertTrue("what must come back with the stream is kept", policy.established().restore());
    }
}
