package com.projectt48.T7.internal.account;

import com.projectt48.T6.enums.enumRefReport;
import com.projectt48.T6.model.modelCircleRights;
import com.projectt48.T7.account.PointCosts;
import org.jspecify.annotations.Nullable;

/** The rules behind {@link PointCosts}. */
public final class Costs {

    private Costs() {
    }

    public static String report(enumRefReport kind) {
        return "report_" + kind.name();
    }

    public static double of(@Nullable modelCircleRights rights, String action) {
        return rights == null ? -1 : rights.cost(action);
    }

    public static double places(@Nullable modelCircleRights rights, int places) {
        final double one = of(rights, PointCosts.PLACE);
        if (one < 0 || places < 0) return -1;
        return Math.round(one * places * 100.0) / 100.0;
    }
}
