package com.projectt48.T7.account;

import com.projectt48.T6.model.modelCircle;
import com.projectt48.T6.model.modelCirclePurchase;
import com.projectt48.T6.model.modelCircleRights;
import com.projectt48.T7.internal.account.CircleCards;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * What the card of a circle shows in the Purchases tab, by the rules of HiF (POINTS-V2.md §4–6; owner, 2026-12-06:
 * « les cercles ne suivent pas le fonctionnement d'achat mis en place », and this logic belongs in T7 as a common
 * base). The client only lays out what this says; the server decides every purchase.
 *
 * <ul>
 *   <li>A circle whose entry threshold is below 0 is not reached with points: the fallen (the lowest, reached by the
 *       reports) and the Masters (named by the administration). It sells nothing; it shows its items only to the
 *       account that holds it (HiF gives it every item of its own circle, checked).</li>
 *   <li>A circle reached (held, or below the one held) shows its items; one not reached shows the way to its
 *       threshold and the rewards it would add to those the account already has.</li>
 * </ul>
 *
 * <p>The items themselves (owned, value, covered) are on {@link ItemOffer}.
 */
public enum CircleCard {
    /** The items of a circle reached. */
    ITEMS,
    /** The circle of the fallen, not the account's: reached by the reports, never with points; no item. */
    FALLEN,
    /** The circle of the Masters, not the account's: named by the administration; no item. */
    MASTERS,
    /** A circle not reached yet: the way to its threshold and what it would add. */
    AHEAD;

    /**
     * @param flags   what HiF says of this circle for the account (reached, items bought)
     * @param circle  the circle in the catalogue
     * @param earlier the circles that come before it in HiF's order ({@code null} entries for unknown ones are
     *                skipped): a circle below 0 with no circle of 0 or more before it is the fallen one, after them
     *                the Masters
     */
    public static CircleCard of(modelCirclePurchase flags, modelCircle circle,
                                @Nullable Iterable<? extends @Nullable modelCircle> earlier) {
        return CircleCards.of(flags, circle, earlier);
    }

    /**
     * The rewards a circle not reached would add: the catalogue gives each circle its rewards accumulated with those
     * below ({@code newReward}), so only those the account lacks are new — less those of its rights, or, while the
     * rights are not read, less those of the circle before it.
     *
     * @param accumulated the rewards of the circle, with those below
     * @param before      the accumulated rewards of the circle before it in HiF's order, {@code null} for the first
     * @param rights      the rights HiF computed for the account, {@code null} while not read
     */
    public static List<String> newRewards(@Nullable List<String> accumulated, @Nullable List<String> before,
                                          @Nullable modelCircleRights rights) {
        return CircleCards.newRewards(accumulated, before, rights);
    }
}
