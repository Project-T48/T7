package com.projectt48.T7.internal.temple;

import com.projectt48.T7.api.stream;
import com.projectt48.T7.host.Journal;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * The small guards of the stream: the watch of the registrations (D10), the reopen after a renewal (D7) and the key
 * lock.
 *
 * <p>T8 {@code webSocket.RegistrationWatchTest}, {@code webSocket.RenewedReopenTest} and
 * {@code client.AccountKeysTest} before phase 3 of HiF T8-VERS-T7.md.
 */
public class TempleGuardsTest {

    @Test
    public void anAnswerCountsForEveryRegistrationSentBeforeIt() {
        final RegistrationWatch watch = new RegistrationWatch();
        final long first = watch.sent();
        final long second = watch.sent();
        assertTrue(watch.unanswered(first));
        watch.answered();
        assertFalse(watch.unanswered(first));
        assertFalse(watch.unanswered(second));
    }

    @Test
    public void aRegistrationSentAfterTheAnswerWaitsForItsOwn() {
        final RegistrationWatch watch = new RegistrationWatch();
        watch.sent();
        watch.answered();
        final long later = watch.sent();
        assertTrue(watch.unanswered(later));
    }

    @Test
    public void onlyT7sRenewalIsOne() {
        assertTrue(RenewedReopen.isRenewal(stream.CLOSE_RETRY, stream.REASON_RENEWED));
        assertTrue(RenewedReopen.isRenewal(1013, "sessionRenewed"));
        assertFalse(RenewedReopen.isRenewal(1013, "maintenance"));
        assertFalse(RenewedReopen.isRenewal(1013, "keys"));
        assertFalse(RenewedReopen.isRenewal(1013, null));
        assertFalse(RenewedReopen.isRenewal(1000, "sessionRenewed"));
    }

    @Test
    public void theReopenIsUsedOnceUntilTheStreamIsEstablished() {
        final RenewedReopen reopen = new RenewedReopen();
        assertTrue(reopen.claim(1013, "sessionRenewed"));
        assertTrue(reopen.used());
        assertFalse(reopen.claim(1013, "sessionRenewed"));
        reopen.reset();
        assertTrue(reopen.claim(1013, "sessionRenewed"));
    }

    @Test
    public void anotherCloseDoesNotUseTheReopen() {
        final RenewedReopen reopen = new RenewedReopen();
        assertFalse(reopen.claim(1013, "maintenance"));
        assertFalse(reopen.used());
    }

    @Test
    public void onlyTheKeyReasonIsTheKeyLock() {
        assertTrue(KeyLock.refusedStream(1013, "keys"));
        assertFalse(KeyLock.refusedStream(1013, "maintenance"));
        assertFalse(KeyLock.refusedStream(1013, "server_full"));
        assertFalse(KeyLock.refusedStream(1013, null));
        assertFalse(KeyLock.refusedStream(1008, "keys"));
        assertFalse(KeyLock.refusedStream(1001, "keys"));
    }

    @Test
    public void theKeyLockIsToldOnce() {
        final KeyLock lock = new KeyLock(Journal.SILENT);
        assertFalse(lock.isRefused());
        assertTrue(lock.refused());
        assertFalse(lock.refused());
        assertTrue(lock.isRefused());
        lock.recovered();
        assertFalse(lock.isRefused());
        assertTrue(lock.refused());
        assertEquals(KeyLock.LOGIN_TAG, "T8Login");
    }
}
