package com.projectt48.T7.account;

import com.projectt48.T6.enums.enumRefCircleCommon;
import com.projectt48.T6.model.modelCircle;
import com.projectt48.T6.model.modelCirclePurchase;
import com.projectt48.T6.model.modelCircleRights;
import com.projectt48.T6.model.modelItemWallet;
import com.projectt48.T7.internal.account.CircleCards;
import com.projectt48.T7.internal.account.Offers;
import org.jspecify.annotations.Nullable;

/**
 * What a row of the Purchases tab offers (POINTS-V2.md §6; HiF T8-VERS-T7.md, phase 5).
 *
 * <p>The server decides the purchase: this only chooses what to show from the wallet it gave. An item's price is that
 * of the circle where it is bought, the same for the four items; what can be spent is what goes beyond the threshold
 * of the circle held, minus everything already spent.
 *
 * <p>T8 {@code ItemOffer} before phase 5.
 */
public enum ItemOffer {
    /** Already bought in this circle: a check mark. */
    OWNED,
    /**
     * The circle sells nothing: its entry threshold is below 0 (the fallen, the Masters), and HiF refuses a purchase
     * there with {@code circle} (owner, 2026-12-01: every item was shown « Acheter »).
     */
    CLOSED,
    /** The wallet is not known yet (or could not be read): nothing can be bought. */
    UNKNOWN,
    /** A Master or a fallen account: the status prevents any purchase. */
    BLOCKED,
    /** Dearer than what can be spent. */
    SHORT,
    /** Can be bought: touching the row asks for a confirmation. */
    BUY;

    public static ItemOffer of(boolean owned, @Nullable modelItemWallet wallet, double price) {
        return Offers.of(owned, wallet, price);
    }

    /**
     * As {@link #of(boolean, modelItemWallet, double)} for an item of a circle whose entry threshold is {@code entry}:
     * a circle below 0 sells nothing ({@link #CLOSED}).
     */
    public static ItemOffer of(boolean owned, double entry, @Nullable modelItemWallet wallet, double price) {
        return Offers.of(owned, entry, wallet, price);
    }

    /** The part, from 0 to 100, of the price that can be spent; a free item is reached, never a division by zero. */
    public static int percent(double have, double price) {
        return Offers.percent(have, price);
    }

    /** What would be left to spend after the purchase, for the confirmation's question. */
    public static double leftAfter(modelItemWallet wallet, double price) {
        return Offers.leftAfter(wallet, price);
    }

    /** True when HiF says this item of the circle belongs to the account; never for what is not an item. */
    public static boolean owned(@Nullable modelCirclePurchase flags, @Nullable enumRefCircleCommon item) {
        return CircleCards.owned(flags, item);
    }

    /**
     * What an item bought in {@code circle} gives (POINTS-V2.md §6: same price for every item of a circle, each gives
     * that circle's value, the best one applies): a size in MB, a count, or a duration in ms for the display time; -1
     * for what is not an item.
     */
    public static long valueIn(modelCircle circle, @Nullable enumRefCircleCommon item) {
        return CircleCards.valueIn(circle, item);
    }

    /** What the account has now for this item, as HiF computed it; -1 while the rights are not read. */
    public static long current(@Nullable modelCircleRights rights, @Nullable enumRefCircleCommon item) {
        return CircleCards.current(rights, item);
    }

    /**
     * True when buying this item here would give nothing now: what the account has is already as much or more. It may
     * still be bought (owner, 2026-11-09); it only counts if the account goes down. Never for an item bought, nor while
     * the rights are not read.
     */
    public static boolean covered(boolean owned, modelCircle circle, @Nullable modelCircleRights rights,
                                  enumRefCircleCommon item) {
        return CircleCards.covered(owned, circle, rights, item);
    }

    /**
     * Why a {@link #BLOCKED} offer is blocked: true when the rights say a Master or a fallen account. False otherwise:
     * HiF also refuses a banished account and an identity entered from another master, which the wallet does not tell
     * apart (owner, 2026-12-06).
     */
    public static boolean blockedByStatus(@Nullable modelCircleRights rights) {
        return CircleCards.blockedByStatus(rights);
    }
}
