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
 * Le rythme des reconnexions : seulement ce qui marchait, délais qui doublent, nombre borné, série relancée par le
 * retour du réseau. Le minuteur est un faux : on déclenche les tentatives à la main, sans attendre.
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
    public void unFluxQuiNAJamaisMarcheNEstPasRelance() {
        assertFalse(policy.lost(false));

        assertTrue(timer.delays.isEmpty());
        assertEquals(0, watch.starts);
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
    public void lesDelaisDoublentPuisSArretentApresLeNombreMaximal() {
        policy.established();

        for (int i = 0; i < reconnection.MAX_ATTEMPTS; i++) {
            assertTrue(policy.lost(false));
            timer.fire();
        }
        // la tentative de trop n'est pas programmée
        assertTrue(policy.lost(false));
        assertNull(timer.next);

        assertEquals(List.of(2_000L, 4_000L, 8_000L, 16_000L, 32_000L, 60_000L, 60_000L, 60_000L), timer.delays);
        assertEquals(reconnection.MAX_ATTEMPTS, attempts.get());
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
    public void abandonnerCoupeLesMinuteursMaisPasLeRetourDuReseau() {
        policy.established();
        policy.lost(false);

        policy.giveUp();
        assertNull(timer.next);
        policy.lost(false);
        assertNull(timer.next);

        watch.networkBack.run();
        assertNotNull(timer.next);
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
