package com.projectt48.T7.internal.account;

import com.projectt48.T6.enums.enumRefCircleCommon;
import com.projectt48.T6.model.modelCircle;
import com.projectt48.T6.model.modelCirclePurchase;
import com.projectt48.T6.model.modelCircleRights;
import com.projectt48.T7.account.CircleCard;
import com.projectt48.T7.account.ItemOffer;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * The cards of the Purchases tab follow HiF's rules (POINTS-V2.md §4–6; owner, 2026-12-06: « les cercles ne suivent
 * pas le fonctionnement d'achat mis en place », then: this logic in T7 as a common base). The circles are those HiF
 * seeds (V1__clean_schema.sql). T8 {@code CircleCardsTest} before T7 1.13.0.
 */
public class CircleCardsTest {

    private static modelCircle circle(int entry, int size, int media, int members, long display, int live,
                                      String... accumulated) {
        final modelCircle circle = new modelCircle();
        circle.setPointEntry(entry);
        circle.setSizeExtraUser(size);
        circle.setNumberExtraUser(media);
        circle.setNumberUserConvers(members);
        circle.setTimeDisplays(display);
        circle.setLiveConnections(live);
        circle.setNewReward(new ArrayList<>(List.of(accumulated)));
        return circle;
    }

    private static modelCirclePurchase flags(boolean reached, enumRefCircleCommon... owned) {
        final modelCirclePurchase flags = new modelCirclePurchase();
        flags.setCircle(reached);
        for (enumRefCircleCommon item : owned) {
            switch (item) {
                case sizeExtraUser -> flags.setSizeExtraUser(true);
                case numberExtraUser -> flags.setNumberExtraUser(true);
                case numberUserConvers -> flags.setNumberUserConvers(true);
                case timeDisplay -> flags.setTimeDisplays(true);
                case liveConnections -> flags.setLiveConnections(true);
                default -> {
                }
            }
        }
        return flags;
    }

    private static modelCircleRights rights(boolean master, boolean fallen, long display, int size, int media,
                                            int members, int live, String... rewards) {
        return new modelCircleRights("c", 1, master, fallen, display, size, media, members, List.of(rewards), Map.of(),
                false, live);
    }

    private static final modelCircle FALLEN = circle(-1, 0, 0, 2, 3_600_000L, 0);
    private static final modelCircle ORIGIN = circle(0, 2, 0, 5, 7_200_000L, 1, "imageMedia");
    private static final modelCircle GOOD_START = circle(90, 2, 1, 7, 14_400_000L, 3, "imageMedia");
    private static final modelCircle IMPERFECT = circle(240, 4, 2, 10, 18_000_000L, 4, "imageMedia", "modifMessage");
    private static final modelCircle MASTERS = circle(-1, 24, 20, 100, 172_800_000L, 0, "imageMedia", "modifMessage",
            "sonMedia", "createProtectedGroup", "createPrivateGroup", "videoMedia");
    /** HiF's order: the fallen first, then the circles by threshold, the Masters last. */
    private static final List<modelCircle> BEFORE_MASTERS = List.of(FALLEN, ORIGIN, GOOD_START, IMPERFECT);

    /** « Les déchus » is below every circle: HiF flags it as reached for every account, but nobody buys in it. */
    @Test
    public void lesDechusNeSontPasUnCercleAtteintPourUnCompteOrdinaire() {
        assertEquals(CircleCard.FALLEN, CircleCard.of(flags(true), FALLEN, List.of()));
        assertEquals("rien avant lui", CircleCard.FALLEN, CircleCard.of(flags(true), FALLEN, null));
        // the fallen account itself: HiF gives it every item of its circle, checked
        assertEquals(CircleCard.ITEMS, CircleCard.of(flags(true, enumRefCircleCommon.values()), FALLEN, List.of()));
    }

    /** « Les Maîtres » are named by the administration: never « disponible dans une prochaine update ». */
    @Test
    public void lesMaitresSontDesignesPasAtteintsAvecDesPoints() {
        assertEquals(CircleCard.MASTERS, CircleCard.of(flags(false), MASTERS, BEFORE_MASTERS));
        assertEquals("un Maître voit les articles de son cercle", CircleCard.ITEMS,
                CircleCard.of(flags(true, enumRefCircleCommon.timeDisplay), MASTERS, BEFORE_MASTERS));
        assertEquals("un cercle inconnu avant lui ne compte pas", CircleCard.FALLEN,
                CircleCard.of(flags(false), MASTERS, Arrays.asList(null, FALLEN)));
    }

    @Test
    public void unCercleAtteintMontreSesArticlesUnCercleAuDessusSonChemin() {
        assertEquals(CircleCard.ITEMS, CircleCard.of(flags(true), ORIGIN, List.of(FALLEN)));
        assertEquals(CircleCard.ITEMS, CircleCard.of(flags(true), GOOD_START, List.of(FALLEN, ORIGIN)));
        assertEquals(CircleCard.AHEAD, CircleCard.of(flags(false), IMPERFECT, List.of(FALLEN, ORIGIN, GOOD_START)));
    }

    /** HiF sends each circle its rewards accumulated with those below: only what the account lacks is new. */
    @Test
    public void unCercleAuDessusNeDebloqueQueCeQueLeCompteNAPas() {
        final modelCircleRights origin = rights(false, false, 7_200_000L, 2, 0, 5, 1, "imageMedia");
        assertEquals(List.of("modifMessage"), CircleCard.newRewards(IMPERFECT.getNewReward(), null, origin));
        assertEquals(List.of(), CircleCard.newRewards(GOOD_START.getNewReward(), null, origin));
        // the rights not read yet: what the circle before did not have
        assertEquals(List.of("modifMessage"),
                CircleCard.newRewards(IMPERFECT.getNewReward(), GOOD_START.getNewReward(), null));
        assertEquals(List.of("imageMedia"), CircleCard.newRewards(ORIGIN.getNewReward(), null, null));
        assertEquals(List.of(), CircleCard.newRewards(null, null, null));
        // a fallen account has no reward: L'origine gives its images back
        final modelCircleRights fallen = rights(false, true, 3_600_000L, 0, 0, 2, 0);
        assertEquals(List.of("imageMedia"), CircleCard.newRewards(ORIGIN.getNewReward(), null, fallen));
    }

    @Test
    public void unArticleAcheteSeLitDansLesDrapeauxDeHiF() {
        final modelCirclePurchase circle = flags(true, enumRefCircleCommon.timeDisplay);
        assertTrue(ItemOffer.owned(circle, enumRefCircleCommon.timeDisplay));
        assertFalse(ItemOffer.owned(circle, enumRefCircleCommon.sizeExtraUser));
        assertFalse("le cercle n'est pas un article", ItemOffer.owned(circle, enumRefCircleCommon.circle));
        assertFalse(ItemOffer.owned(null, enumRefCircleCommon.timeDisplay));
        assertFalse(ItemOffer.owned(circle, null));
    }

    @Test
    public void unArticleDonneLaValeurDeSonCercle() {
        assertEquals(4, ItemOffer.valueIn(IMPERFECT, enumRefCircleCommon.sizeExtraUser));
        assertEquals(2, ItemOffer.valueIn(IMPERFECT, enumRefCircleCommon.numberExtraUser));
        assertEquals(10, ItemOffer.valueIn(IMPERFECT, enumRefCircleCommon.numberUserConvers));
        assertEquals(18_000_000L, ItemOffer.valueIn(IMPERFECT, enumRefCircleCommon.timeDisplay));
        assertEquals(4, ItemOffer.valueIn(IMPERFECT, enumRefCircleCommon.liveConnections));
        assertEquals(-1, ItemOffer.valueIn(IMPERFECT, enumRefCircleCommon.circle));
        assertEquals(-1, ItemOffer.valueIn(IMPERFECT, null));
    }

    /** The best item applies: one that gives no more than what the account has is covered, but still for sale. */
    @Test
    public void unArticleQuiNApporteRienDeMieuxEstCouvert() {
        // HiF's defaults without purchase: size 2, media 0, members 5, 2 h, live 0
        final modelCircleRights defaults = rights(false, false, 7_200_000L, 2, 0, 5, 0, "imageMedia");
        assertEquals(7_200_000L, ItemOffer.current(defaults, enumRefCircleCommon.timeDisplay));
        assertEquals(-1, ItemOffer.current(null, enumRefCircleCommon.timeDisplay));
        assertTrue("L'origine donne 2 Mo, autant que la valeur de départ",
                ItemOffer.covered(false, ORIGIN, defaults, enumRefCircleCommon.sizeExtraUser));
        assertTrue(ItemOffer.covered(false, ORIGIN, defaults, enumRefCircleCommon.timeDisplay));
        assertFalse(ItemOffer.covered(false, ORIGIN, defaults, enumRefCircleCommon.liveConnections));
        assertFalse(ItemOffer.covered(false, GOOD_START, defaults, enumRefCircleCommon.timeDisplay));
        assertFalse("un article acheté n'est pas couvert", ItemOffer.covered(true, ORIGIN, defaults,
                enumRefCircleCommon.sizeExtraUser));
        assertFalse("droits pas encore lus", ItemOffer.covered(false, ORIGIN, null, enumRefCircleCommon.sizeExtraUser));
    }

    /** « Maître ou déchu » only when the rights say so: HiF also refuses a banished account or an entered identity. */
    @Test
    public void unRefusDeStatutNeDitMaitreOuDechuQueSiCEstLeCas() {
        assertTrue(ItemOffer.blockedByStatus(rights(true, false, 0, 0, 0, 0, 0)));
        assertTrue(ItemOffer.blockedByStatus(rights(false, true, 0, 0, 0, 0, 0)));
        assertFalse(ItemOffer.blockedByStatus(rights(false, false, 0, 0, 0, 0, 0)));
        assertFalse(ItemOffer.blockedByStatus(null));
    }
}
