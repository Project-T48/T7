package com.projectt48.T7.account;

import com.projectt48.T6.enums.enumRefReport;
import com.projectt48.T6.model.modelCircleRights;
import com.projectt48.T7.internal.account.Costs;
import org.jspecify.annotations.Nullable;

/**
 * What an action costs the current account (HiF 2.0.0-beta-19, APRES-TESTS.md §10): its price divided by the weight of
 * its circle, taken from its spendable points. HiF computes the costs and sends them with the circle rights; the
 * client only says them before acting. -1 when HiF did not say (an older server, rights not read yet).
 *
 * <p>T8 {@code PointCosts} before phase 5 of HiF T8-VERS-T7.md.
 */
public interface PointCosts {

    String VOTE = "vote";
    String PLACE = "place";

    /** The cost key of a report of this kind. */
    static String report(enumRefReport kind) {
        return Costs.report(kind);
    }

    /** What this action costs, or -1. */
    static double of(@Nullable modelCircleRights rights, String action) {
        return Costs.of(rights, action);
    }

    /**
     * About what these survey places cost (HiF divides their sum by the weight, this multiplies the rounded cost of
     * one: the two may differ by a few hundredths), or -1.
     */
    static double places(@Nullable modelCircleRights rights, int places) {
        return Costs.places(rights, places);
    }
}
