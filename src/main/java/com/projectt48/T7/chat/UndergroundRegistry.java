package com.projectt48.T7.chat;

import com.projectt48.T6.model.modelGroup;
import com.projectt48.T6.model.modelReportedUser;
import com.projectt48.T7.host.Clock;
import com.projectt48.T7.internal.chat.UndergroundTable;
import org.jspecify.annotations.Nullable;

import java.util.Collection;

/**
 * The reported accounts of a Temple and the tier each one is in, as HiF decides it (HiF UNDERGROUND.md §6.2): the last
 * one is the 13th circle, whose accounts live apart, in the Underground. The client computes nothing from the reports.
 *
 * <p>Read from the display, written from the stream and the services: thread-safe.
 *
 * <p>T8 {@code session.ReportRegistry} before phase 2 of HiF T8-VERS-T7.md, {@code OstracismRegistry} before T7 1.51.0.
 */
public interface UndergroundRegistry {

    /** An empty registry, one per Temple; the clock says whether a tier still runs. */
    static UndergroundRegistry create(Clock clock) {
        return new UndergroundTable(clock::now);
    }

    /**
     * Replaces the reported accounts by the server's list (it used to add to the previous one: each restart of the
     * service doubled the entries). Nothing when the list is missing.
     */
    void replaceAll(@Nullable Collection<modelReportedUser> reported);

    /** Files the report of an account, which replaces the previous one. */
    void put(modelReportedUser report);

    /** The report of this account, or {@code null} when it has none. */
    @Nullable modelReportedUser find(@Nullable String idUser);

    /**
     * Is this account in the last tier now, the 13th circle? It then lives in the Underground, with the other accounts of
     * the last tier only.
     */
    boolean inLastTier(@Nullable String idUser);

    /** What this account may do on this Temple: everything, or what the Underground leaves it. */
    default UndergroundRights rights(@Nullable String idUser) {
        return UndergroundRights.of(inLastTier(idUser));
    }

    /**
     * Will the other account of this conversation only read it later? It is in the 13th circle and {@code viewer} is not:
     * the conversation goes on, its messages wait for the exit (HiF UNDERGROUND.md §6.4).
     */
    default boolean readLater(@Nullable modelGroup group, @Nullable String viewer) {
        if (group == null || viewer == null || !group.isConversation() || inLastTier(viewer)) return false;
        return inLastTier(group.conversationPartner(viewer));
    }

    /** Forgets every report: the session changes account. */
    void clear();
}
