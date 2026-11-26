package com.projectt48.T7.internal.host;

import com.projectt48.T7.host.Clock;
import com.projectt48.T7.host.Host;
import com.projectt48.T7.host.Journal;
import com.projectt48.T7.host.Store;
import com.projectt48.T7.testkit.FakeClock;
import com.projectt48.T7.testkit.RecordingJournal;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

/** The real clock and the simulated one used by the scenarios. */
public class ClockTest {

    @Test
    public void theRealClockRunsATaskAfterItsDelayOnItsOwnThread() throws InterruptedException {
        try (SystemClock clock = new SystemClock(Journal.SILENT)) {
            final CountDownLatch ran = new CountDownLatch(1);
            final String[] thread = new String[1];
            final long start = System.nanoTime();
            clock.schedule(() -> {
                thread[0] = Thread.currentThread().getName();
                ran.countDown();
            }, 50);
            assertTrue(ran.await(5, TimeUnit.SECONDS));
            assertTrue(System.nanoTime() - start >= TimeUnit.MILLISECONDS.toNanos(40));
            assertEquals("t7Clock", thread[0]);
            assertNotEquals(Thread.currentThread().getName(), thread[0]);
        }
    }

    @Test
    public void aCancelledTaskNeverRuns() throws InterruptedException {
        try (SystemClock clock = new SystemClock(Journal.SILENT)) {
            final AtomicBoolean ran = new AtomicBoolean();
            clock.schedule(() -> ran.set(true), 100).cancel();
            final CountDownLatch later = new CountDownLatch(1);
            clock.schedule(later::countDown, 200);
            assertTrue(later.await(5, TimeUnit.SECONDS));
            assertFalse(ran.get());
        }
    }

    @Test
    public void aFailingTaskIsJournaledAndTheNextOneStillRuns() throws InterruptedException {
        final RecordingJournal journal = new RecordingJournal();
        try (SystemClock clock = new SystemClock(journal)) {
            clock.schedule(() -> {
                throw new IllegalStateException("boom");
            }, 0);
            final CountDownLatch next = new CountDownLatch(1);
            clock.schedule(next::countDown, 20);
            assertTrue(next.await(5, TimeUnit.SECONDS));
        }
        assertEquals(1, journal.find(Journal.Level.ERROR, "a scheduled task failed").size());
    }

    @Test
    public void theSimulatedClockRunsTheDueTimersInTheirOrder() {
        final FakeClock clock = new FakeClock(1_000);
        final List<String> ran = new ArrayList<>();
        clock.schedule(() -> ran.add("30s"), 30_000);
        clock.schedule(() -> ran.add("10s"), 10_000);
        clock.schedule(() -> ran.add("10s again"), 10_000);
        clock.advance(20_000);
        assertEquals(List.of("10s", "10s again"), ran);
        assertEquals(21_000, clock.now());
        clock.advance(10_000);
        assertEquals(List.of("10s", "10s again", "30s"), ran);
        assertEquals(0, clock.pending());
    }

    @Test
    public void aTimerScheduledByATimerRunsWhenItIsDueWithinTheSameAdvance() {
        final FakeClock clock = new FakeClock(0);
        final List<Long> ran = new ArrayList<>();
        clock.schedule(() -> {
            ran.add(clock.now());
            clock.schedule(() -> ran.add(clock.now()), 5_000);
        }, 5_000);
        clock.advance(12_000);
        assertEquals(List.of(5_000L, 10_000L), ran);
        assertEquals(12_000, clock.now());
    }

    @Test
    public void aCancelledSimulatedTimerNeverRuns() {
        final FakeClock clock = new FakeClock(0);
        final AtomicBoolean ran = new AtomicBoolean();
        clock.schedule(() -> ran.set(true), 1_000).cancel();
        clock.advance(5_000);
        assertFalse(ran.get());
    }

    @Test
    public void aHostWithTheRealClockKeepsWhatItWasGiven() {
        final Store store = Store.inMemory();
        final Host host = Host.of(store, Journal.SILENT);
        assertTrue(host.clock() instanceof SystemClock);
        assertEquals(store, host.store());
        ((SystemClock) host.clock()).close();
    }
}
