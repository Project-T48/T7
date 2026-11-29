package com.projectt48.T7.chat;

import com.projectt48.T6.model.modelReportedUser;
import com.projectt48.T7.host.Clock;
import com.projectt48.T7.internal.chat.OstracismTable;
import org.jspecify.annotations.Nullable;

import java.util.Collection;

/**
 * The reported accounts of a Temple and how long they stay in Ostracism (the circle of the banished, HiF LEXIQUE.md
 * N14), as HiF decides it (HiF APRES-TESTS.md §11): the client no longer computes the banishment from the number of
 * reports.
 *
 * <p>Read from the display, written from the stream and the services: thread-safe.
 *
 * <p>T8 {@code session.ReportRegistry} before phase 2 of HiF T8-VERS-T7.md.
 */
public interface OstracismRegistry {

    /** An empty registry, one per Temple; the clock says whether a banishment still runs. */
    static OstracismRegistry create(Clock clock) {
        return new OstracismTable(clock::now);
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

    /** Is this account in Ostracism now, as HiF decided? */
    boolean isSuspended(@Nullable String idUser);

    /** Forgets every report: the session changes account. */
    void clear();
}
