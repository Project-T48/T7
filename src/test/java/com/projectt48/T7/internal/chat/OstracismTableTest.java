package com.projectt48.T7.internal.chat;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import com.projectt48.T6.model.modelReportedUser;

import org.junit.Test;

import java.util.Arrays;
import com.projectt48.T7.chat.OstracismRegistry;

/**
 * The banishments of the 13th circle as HiF decided them: who is banished, and until when. The clock is the test's.
 *
 * <p>T8 {@code session.ReportRegistryTest} before phase 2 of HiF T8-VERS-T7.md.
 */
public class OstracismTableTest {

    private static final long HOUR = 3_600_000L;

    private long now = 1_000_000 * HOUR;
    private final OstracismRegistry registry = new OstracismTable(() -> now);

    /** An account as HiF gives it: among four tiers, the one it reached at {@code since}, and the end HiF decided. */
    private static modelReportedUser report(String idUser, int tier, long since) {
        final modelReportedUser report = new modelReportedUser();
        report.setIdUserReported(idUser);
        report.setLastDateReport(since);
        report.setFalls(tier);
        report.setTier(tier);
        report.setTierCount(4);
        report.setTierSince(since);
        report.setTierUntil(since + new long[]{0, 24, 72, 168, 180 * 24}[tier] * HOUR);
        return report;
    }

    @Test
    public void unUtilisateurSansSignalementN_estPasExpulse() {
        assertFalse(registry.isSuspended("alice"));
        assertNull(registry.find("alice"));
    }

    @Test
    public void aTemporaryTierHoldsTheAccountWithoutSuspendingIt() {
        for (int tier = 1; tier <= 3; tier++) {
            registry.put(report("alice", tier, now - HOUR));
            assertTrue(registry.find("alice").isHeldAt(now));
            assertFalse("among the fallen, the account still reads and writes", registry.isSuspended("alice"));
        }
    }

    @Test
    public void theLastTierSuspendsUntilItsEnd() {
        registry.put(report("alice", 4, now - 179 * 24 * HOUR));
        assertTrue(registry.isSuspended("alice"));

        now += 25 * HOUR;
        assertFalse(registry.isSuspended("alice"));
        assertFalse(registry.find("alice").isHeldAt(now));
    }

    @Test
    public void putRemplaceLeSignalementDuMemeUtilisateur() {
        registry.put(report("alice", 1, 0));
        final modelReportedUser latest = report("alice", 2, 0);
        registry.put(latest);
        registry.put(report("bob", 1, 0));

        assertSame(latest, registry.find("alice"));
        assertEquals(2, registry.find("alice").getFalls());
    }

    @Test
    public void replaceAllRemplaceLaListeAuLieuDeLAjouter() {
        registry.put(report("alice", 4, now));
        registry.replaceAll(Arrays.asList(report("bob", 4, now)));

        assertNull(registry.find("alice"));
        assertTrue(registry.isSuspended("bob"));
    }

    @Test
    public void replaceAllAvecUneListeNulleNeChangeRien() {
        registry.put(report("alice", 4, now));
        registry.replaceAll(null);
        assertTrue(registry.isSuspended("alice"));
    }

    @Test
    public void unSignalementSansIdentifiantNeDesignePersonneEtNeFaitPasLever() {
        registry.put(report(null, 4, now));
        registry.put(report("alice", 4, now));

        assertNull(registry.find(null));
        assertFalse(registry.isSuspended(null));
        assertTrue(registry.isSuspended("alice"));
    }

    @Test
    public void clearOublieTousLesSignalements() {
        registry.put(report("alice", 4, now));
        registry.clear();
        assertFalse(registry.isSuspended("alice"));
    }
}
