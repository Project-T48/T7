package com.projectt48.T7.internal.identity;

import com.projectt48.T7.identity.NarthexVisit;
import org.jspecify.annotations.Nullable;

/**
 * A {@link NarthexVisit} as the store keeps it: the fields of T8's {@code identity.KnownInstance} before phase 2, name
 * for name. Plain fields for Gson.
 */
public final class NarthexEntry {

    private @Nullable String server;
    private @Nullable String fingerprint;
    private @Nullable Double points;
    private @Nullable String circle;
    private long seenAt;

    /** For Gson. */
    @SuppressWarnings("unused")
    private NarthexEntry() {
    }

    NarthexEntry(NarthexVisit visit) {
        this.server = visit.server();
        this.fingerprint = visit.fingerprint();
        this.points = visit.points();
        this.circle = visit.circle();
        this.seenAt = visit.seenAt();
    }

    /** The visit, or {@code null} when the address is missing (such an entry is left out). */
    @Nullable NarthexVisit visit() {
        if (server == null || server.isEmpty()) return null;
        return new NarthexVisit(server, fingerprint == null ? "" : fingerprint, points, circle, seenAt);
    }
}
