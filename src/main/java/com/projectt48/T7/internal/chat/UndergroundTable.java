package com.projectt48.T7.internal.chat;

import com.projectt48.T6.model.modelReportedUser;
import com.projectt48.T7.chat.UndergroundRegistry;
import org.jspecify.annotations.Nullable;

import java.util.Collection;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.LongSupplier;

/**
 * The {@link UndergroundRegistry}: a copy at each write (they are rare) keeps the walks safe from concurrent changes, and
 * the writes that compose (replace, add while removing the old entry) take the list's lock.
 */
public final class UndergroundTable implements UndergroundRegistry {

    private final CopyOnWriteArrayList<modelReportedUser> reports = new CopyOnWriteArrayList<>();
    private final LongSupplier clockMs;

    public UndergroundTable(LongSupplier clockMs) {
        this.clockMs = clockMs;
    }

    @Override
    public void replaceAll(@Nullable Collection<modelReportedUser> reported) {
        if (reported == null) return;
        synchronized (reports) {
            reports.clear();
            reports.addAll(reported);
        }
    }

    @Override
    public void put(modelReportedUser report) {
        synchronized (reports) {
            for (modelReportedUser existing : reports) {
                if (sameUser(existing, report.getIdUserReported())) {
                    reports.remove(existing);
                    break;
                }
            }
            reports.add(report);
        }
    }

    @Override
    public @Nullable modelReportedUser find(@Nullable String idUser) {
        for (modelReportedUser report : reports) {
            if (sameUser(report, idUser)) return report;
        }
        return null;
    }

    @Override
    public boolean inLastTier(@Nullable String idUser) {
        final modelReportedUser report = find(idUser);
        return report != null && report.isBannedAt(clockMs.getAsLong());
    }

    @Override
    public void clear() {
        synchronized (reports) {
            reports.clear();
        }
    }

    /** The id of a report may be missing (an incomplete message of the server): it then names nobody. */
    private static boolean sameUser(modelReportedUser report, @Nullable String idUser) {
        final String reported = report.getIdUserReported();
        return reported != null && reported.equals(idUser);
    }
}
