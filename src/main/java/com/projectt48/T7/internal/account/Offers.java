package com.projectt48.T7.internal.account;

import com.projectt48.T6.model.modelItemWallet;
import com.projectt48.T7.account.ItemOffer;
import org.jspecify.annotations.Nullable;

/** The rules behind {@link ItemOffer}. */
public final class Offers {

    private Offers() {
    }

    public static ItemOffer of(boolean owned, @Nullable modelItemWallet wallet, double price) {
        if (owned) return ItemOffer.OWNED;
        if (wallet == null) return ItemOffer.UNKNOWN;
        if (!wallet.canBuy()) return ItemOffer.BLOCKED;
        return price <= wallet.spendable() ? ItemOffer.BUY : ItemOffer.SHORT;
    }

    public static ItemOffer of(boolean owned, double entry, @Nullable modelItemWallet wallet, double price) {
        if (owned) return ItemOffer.OWNED;
        // as HiF's CircleRights.buy: a circle whose threshold is below 0 does not sell
        if (entry < 0) return ItemOffer.CLOSED;
        return of(false, wallet, price);
    }

    public static int percent(double have, double price) {
        if (price <= 0) return 100;
        if (Double.isNaN(have) || have <= 0) return 0;
        return (int) Math.min(100, Math.floor(have * 100 / price));
    }

    public static double leftAfter(modelItemWallet wallet, double price) {
        return wallet.spendable() - price;
    }
}
