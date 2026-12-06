package com.projectt48.T7.internal.account;

import com.projectt48.T6.enums.enumRefCircleCommon;
import com.projectt48.T6.model.modelCircle;
import com.projectt48.T6.model.modelCirclePurchase;
import com.projectt48.T6.model.modelCircleRights;
import com.projectt48.T7.account.CircleCard;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** The rules behind {@link CircleCard} (HiF POINTS-V2.md §4–6). */
public final class CircleCards {

    private CircleCards() {
    }

    public static CircleCard of(modelCirclePurchase flags, modelCircle circle,
                                @Nullable Iterable<? extends @Nullable modelCircle> earlier) {
        if (circle.getPointEntry() < 0) {
            // HiF gives a Master or a fallen account every item of its own circle; nobody buys anything in it
            if (flags.isCircle() && ownsAny(flags)) return CircleCard.ITEMS;
            return lowest(earlier) ? CircleCard.FALLEN : CircleCard.MASTERS;
        }
        return flags.isCircle() ? CircleCard.ITEMS : CircleCard.AHEAD;
    }

    /** True when no circle with a threshold of 0 or more comes before: a circle below 0 there is the fallen one. */
    static boolean lowest(@Nullable Iterable<? extends @Nullable modelCircle> earlier) {
        if (earlier == null) return true;
        for (modelCircle before : earlier) {
            if (before != null && before.getPointEntry() >= 0) return false;
        }
        return true;
    }

    /** True when HiF says at least one item of this circle belongs to the account. */
    static boolean ownsAny(modelCirclePurchase flags) {
        for (enumRefCircleCommon item : enumRefCircleCommon.values()) {
            if (owned(flags, item)) return true;
        }
        return false;
    }

    public static List<String> newRewards(@Nullable List<String> accumulated, @Nullable List<String> before,
                                          @Nullable modelCircleRights rights) {
        final Set<String> added = new LinkedHashSet<>();
        if (accumulated != null) added.addAll(accumulated);
        final List<String> had = rights != null ? rights.rewards() : before;
        if (had != null) had.forEach(added::remove);
        return new ArrayList<>(added);
    }

    public static boolean owned(@Nullable modelCirclePurchase flags, @Nullable enumRefCircleCommon item) {
        if (flags == null || item == null) return false;
        return switch (item) {
            case sizeExtraUser -> flags.isSizeExtraUser();
            case numberExtraUser -> flags.isNumberExtraUser();
            case numberUserConvers -> flags.isNumberUserConvers();
            case timeDisplay -> flags.isTimeDisplays();
            case liveConnections -> flags.isLiveConnections();
            default -> false;
        };
    }

    public static long valueIn(modelCircle circle, @Nullable enumRefCircleCommon item) {
        if (item == null) return -1;
        return switch (item) {
            case sizeExtraUser -> circle.getSizeExtraUser();
            case numberExtraUser -> circle.getNumberExtraUser();
            case numberUserConvers -> circle.getNumberUserConvers();
            case timeDisplay -> circle.getTimeDisplays();
            case liveConnections -> circle.getLiveConnections();
            default -> -1;
        };
    }

    public static long current(@Nullable modelCircleRights rights, @Nullable enumRefCircleCommon item) {
        if (rights == null || item == null) return -1;
        return switch (item) {
            case sizeExtraUser -> rights.sizeExtraUser();
            case numberExtraUser -> rights.numberExtraUser();
            case numberUserConvers -> rights.numberUserConvers();
            case timeDisplay -> rights.timeDisplay();
            case liveConnections -> rights.liveConnections();
            default -> -1;
        };
    }

    public static boolean covered(boolean owned, modelCircle circle, @Nullable modelCircleRights rights,
                                  enumRefCircleCommon item) {
        if (owned) return false;
        final long now = current(rights, item);
        final long here = valueIn(circle, item);
        return now >= 0 && here >= 0 && now >= here;
    }

    public static boolean blockedByStatus(@Nullable modelCircleRights rights) {
        return rights != null && (rights.master() || rights.fallen());
    }
}
