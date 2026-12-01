package com.projectt48.T7.internal.account;

import com.projectt48.T6.enums.enumRefReport;
import com.projectt48.T6.model.modelCircle;
import com.projectt48.T6.model.modelCircleRights;
import com.projectt48.T6.model.modelItemWallet;
import com.projectt48.T6.model.modelUserWs;
import com.projectt48.T7.account.CircleRule;
import com.projectt48.T7.account.ItemOffer;
import com.projectt48.T7.account.MediaKind;
import com.projectt48.T7.account.PointCosts;
import org.junit.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * The circle rule, the costs and the purchases' offers (T8's CompilCircleRuleTest, MediaSizeRoundingTest,
 * PointCostsTest and ItemOfferTest before phase 5).
 */
public class AccountRulesTest {

    private static final long HOUR = 3_600_000L;
    private static final long MB = 1024L * 1024L;
    /** 125 points, threshold 90, 25 spent: 10 to spend. */
    private static final modelItemWallet ADA_WALLET = new modelItemWallet(125, 90, 25, 10, true);

    private static modelCircle circle(String id, int lawLevel, long timeDisplays) {
        final modelCircle circle = new modelCircle();
        circle.setIdCircle(id);
        circle.setLawLevel(lawLevel);
        circle.setTimeDisplays(timeDisplays);
        return circle;
    }

    private static List<modelCircle> circles() {
        return Arrays.asList(circle("zero", 0, HOUR), circle("free", 1, 2 * HOUR), circle("gold", 3, 24 * HOUR));
    }

    private static modelCircleRights ada() {
        return new modelCircleRights("free", 1, false, false, 4 * HOUR, 2, 1, 5, List.of("imageMedia"));
    }

    private static modelCircleRights costs(Map<String, Double> costs) {
        return new modelCircleRights("c", 1, false, false, 1, 1, 1, 1, List.of(), costs);
    }

    @Test
    public void theRightsOfTheAccountAreHiFs() {
        final CircleRule rule = CircleRule.of(null, circles(), ada());
        assertTrue(rule.isResolved());
        assertEquals("free", rule.actualCircle().getIdCircle());
        assertEquals(1, rule.lawLevel());
        assertEquals(4 * HOUR, rule.timeDisplay());
        assertEquals(2, rule.sizeMegabytes());
        assertEquals(2L * MB, rule.sizeBytes());
        assertEquals("4 h of display give 4 min of media", 4, rule.mediaDurationMinutes());
        assertEquals(1, rule.mediaCount());
        assertEquals(5, rule.conversationMembers());
        assertTrue(rule.grants(MediaKind.IMAGE, false));
        assertFalse(rule.grants(MediaKind.VIDEO, true));
        assertFalse(rule.grants(MediaKind.SOUND, true));
    }

    @Test
    public void withoutRightsNorCircleNothingIsDeduced() {
        final CircleRule rule = CircleRule.of(new modelUserWs(), circles(), null);
        assertFalse(rule.isResolved());
        assertNull(rule.actualCircle());
        assertEquals(0, rule.timeDisplay());
        assertEquals(0, rule.lawLevel());
        assertTrue("the caller's default", rule.grants(MediaKind.IMAGE, true));
    }

    @Test
    public void aCircleTheCatalogueDoesNotKnowIsNotResolved() {
        final CircleRule rule = CircleRule.of(null, null, ada());
        assertNull(rule.actualCircle());
        assertFalse(rule.isResolved());
        assertNull(rule.circle(null));
        assertEquals("the rights stay HiF's", 4 * HOUR, rule.timeDisplay());
    }

    @Test
    public void mediaCountEveryStartedUnit() {
        assertEquals(0, CircleRule.imageSizeMegabytes(0));
        assertEquals(1, CircleRule.imageSizeMegabytes(300 * 1024));
        assertEquals(1, CircleRule.imageSizeMegabytes(MB));
        assertEquals("5.9 MB is over a 5 MB rule", 6, CircleRule.imageSizeMegabytes(5 * MB + 900 * 1024));
        assertEquals(0, CircleRule.imageSizeMegabytes(-5));
        assertEquals(6, CircleRule.videoDurationMinutes(5 * 60_000L + 30_000L));
        assertEquals(5, CircleRule.videoDurationMinutes(5 * 60_000L));
        assertEquals(2, CircleRule.mediaDurationLimitMinutes(2 * HOUR));
        assertEquals(0, CircleRule.mediaDurationLimitMinutes(-HOUR));
    }

    @Test
    public void theCostsAreReadFromTheRights() {
        final modelCircleRights origin = costs(Map.of("vote", 5.0, "place", 5.0, "report_user", 50.0));
        assertEquals(5.0, PointCosts.of(origin, PointCosts.VOTE), 1e-9);
        assertEquals(50.0, PointCosts.of(origin, PointCosts.report(enumRefReport.user)), 1e-9);
        assertEquals(50.0, PointCosts.places(origin, 10), 1e-9);
    }

    @Test
    public void anUnknownCostIsMinusOne() {
        assertEquals(-1, PointCosts.of(null, PointCosts.VOTE), 1e-9);
        assertEquals(-1, PointCosts.of(costs(Map.of()), PointCosts.VOTE), 1e-9);
        assertEquals(-1, PointCosts.of(new modelCircleRights("c", 1, false, false, 1, 1, 1, 1, List.of()), "vote"), 1e-9);
        assertEquals(-1, PointCosts.of(costs(null), "vote"), 1e-9);
        assertEquals(-1, PointCosts.places(null, 3), 1e-9);
    }

    @Test
    public void theOfferFollowsTheWallet() {
        assertEquals(ItemOffer.OWNED, ItemOffer.of(true, null, 25));
        assertEquals(ItemOffer.OWNED, ItemOffer.of(true, new modelItemWallet(0, 0, 0, 0, false), 25));
        assertEquals(ItemOffer.UNKNOWN, ItemOffer.of(false, null, 0));
        assertEquals(ItemOffer.BLOCKED, ItemOffer.of(false, new modelItemWallet(500, 90, 0, 410, false), 5));
        assertEquals(ItemOffer.BUY, ItemOffer.of(false, ADA_WALLET, 10));
        assertEquals(ItemOffer.BUY, ItemOffer.of(false, ADA_WALLET, 9.99));
        assertEquals(ItemOffer.SHORT, ItemOffer.of(false, ADA_WALLET, 10.01));
        assertEquals(ItemOffer.SHORT, ItemOffer.of(false, ADA_WALLET, 25));
    }

    /** A circle below 0 (the fallen, the Masters) sells nothing, even at price 0 (owner, 2026-12-01). */
    @Test
    public void aCircleBelowZeroSellsNothing() {
        assertEquals(ItemOffer.CLOSED, ItemOffer.of(false, -1, ADA_WALLET, 0));
        assertEquals("what its status gave stays checked", ItemOffer.OWNED, ItemOffer.of(true, -1, ADA_WALLET, 0));
        assertEquals(ItemOffer.BUY, ItemOffer.of(false, 0, ADA_WALLET, 5));
        assertEquals(ItemOffer.SHORT, ItemOffer.of(false, 90, ADA_WALLET, 25));
        assertEquals(ItemOffer.UNKNOWN, ItemOffer.of(false, 90, null, 25));
    }

    @Test
    public void theProgressAndWhatIsLeft() {
        assertEquals(40, ItemOffer.percent(10, 25));
        assertEquals(100, ItemOffer.percent(30, 25));
        assertEquals(0, ItemOffer.percent(-4, 25));
        assertEquals(0, ItemOffer.percent(Double.NaN, 25));
        assertEquals("a free item is reached", 100, ItemOffer.percent(0, 0));
        assertEquals("never rounded up to reached", 99, ItemOffer.percent(24.99, 25));
        assertEquals(5, ItemOffer.leftAfter(ADA_WALLET, 5), 0);
        assertEquals(0, ItemOffer.leftAfter(ADA_WALLET, 10), 0);
    }
}
