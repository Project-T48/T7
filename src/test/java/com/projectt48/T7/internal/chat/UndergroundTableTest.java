package com.projectt48.T7.internal.chat;

import com.projectt48.T6.enums.enumConversationWriting;
import com.projectt48.T7.chat.ConversationSide;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import com.projectt48.T6.model.modelReportedUser;

import org.junit.Test;

import java.util.Arrays;
import com.projectt48.T6.model.modelGroup;
import com.projectt48.T7.chat.UndergroundRights;
import com.projectt48.T7.chat.UndergroundRegistry;

/**
 * The tiers as HiF decided them: who is in the last one, the 13th circle, and until when. The clock is the test's.
 *
 * <p>T8 {@code session.ReportRegistryTest} before phase 2 of HiF T8-VERS-T7.md.
 */
public class UndergroundTableTest {

    private static final long HOUR = 3_600_000L;

    private long now = 1_000_000 * HOUR;
    private final UndergroundRegistry registry = new UndergroundTable(() -> now);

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
        assertFalse(registry.inLastTier("alice"));
        assertNull(registry.find("alice"));
    }

    @Test
    public void aTemporaryTierHoldsTheAccountWithoutSuspendingIt() {
        for (int tier = 1; tier <= 3; tier++) {
            registry.put(report("alice", tier, now - HOUR));
            assertTrue(registry.find("alice").isHeldAt(now));
            assertFalse("among the fallen, the account still reads and writes", registry.inLastTier("alice"));
        }
    }

    @Test
    public void theLastTierSuspendsUntilItsEnd() {
        registry.put(report("alice", 4, now - 179 * 24 * HOUR));
        assertTrue(registry.inLastTier("alice"));

        now += 25 * HOUR;
        assertFalse(registry.inLastTier("alice"));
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
        assertTrue(registry.inLastTier("bob"));
    }

    @Test
    public void replaceAllAvecUneListeNulleNeChangeRien() {
        registry.put(report("alice", 4, now));
        registry.replaceAll(null);
        assertTrue(registry.inLastTier("alice"));
    }

    @Test
    public void unSignalementSansIdentifiantNeDesignePersonneEtNeFaitPasLever() {
        registry.put(report(null, 4, now));
        registry.put(report("alice", 4, now));

        assertNull(registry.find(null));
        assertFalse(registry.inLastTier(null));
        assertTrue(registry.inLastTier("alice"));
    }

    @Test
    public void clearOublieTousLesSignalements() {
        registry.put(report("alice", 4, now));
        registry.clear();
        assertFalse(registry.inLastTier("alice"));
    }

    @Test
    public void theUndergroundLeavesNeitherVoteNorReportNorPurchase() {
        registry.put(report("alice", 4, now - HOUR));
        registry.put(report("carol", 3, now - HOUR));
        assertEquals(new UndergroundRights(false, false, false, false, false), registry.rights("alice"));
        assertEquals("a temporary tier separates nobody", UndergroundRights.of(false), registry.rights("carol"));
        assertTrue(registry.rights("bob").votes());
    }

    @Test
    public void theOtherOneOfAConversationLetsTheThirteenthCircleWrite() {
        final modelGroup talk = new modelGroup();
        talk.setConversation("bob", "alice");
        assertEquals(ConversationSide.ORDINARY, registry.conversationSide(talk, "bob"));
        registry.put(report("alice", 4, now - HOUR));
        assertEquals("locked by default", ConversationSide.ONLY_READS, registry.conversationSide(talk, "alice"));
        talk.setConversationWriting(enumConversationWriting.locked);
        assertEquals(ConversationSide.MAY_OPEN, registry.conversationSide(talk, "bob"));
        assertEquals(ConversationSide.ONLY_READS, registry.conversationSide(talk, "alice"));
        assertFalse(registry.conversationSide(talk, "alice").writes());
        talk.setConversationWriting(enumConversationWriting.opened);
        assertEquals(ConversationSide.MAY_CLOSE, registry.conversationSide(talk, "bob"));
        assertEquals(ConversationSide.LET_WRITE, registry.conversationSide(talk, "alice"));
        assertTrue(registry.conversationSide(talk, "alice").writes());
        assertEquals(ConversationSide.ORDINARY, registry.conversationSide(null, "bob"));
        assertEquals(ConversationSide.ORDINARY, registry.conversationSide(new modelGroup(), "alice"));
        registry.put(report("bob", 4, now - HOUR));
        assertEquals("two banished talk freely", ConversationSide.ORDINARY, registry.conversationSide(talk, "alice"));
        now += 180 * 24 * HOUR;
        assertEquals("the stay ended", ConversationSide.ORDINARY, registry.conversationSide(talk, "alice"));
    }
}
