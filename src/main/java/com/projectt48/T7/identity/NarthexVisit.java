package com.projectt48.T7.identity;

import org.jspecify.annotations.Nullable;

/**
 * A Narthex the account visited (owner, 2026-11-16): the same identity everywhere, but each Temple keeps its own
 * points, groups and rules. What the last visit read, to show the points the account holds there.
 *
 * <p>T8 {@code identity.KnownInstance} before phase 2 of HiF T8-VERS-T7.md.
 *
 * @param server      its public address, as it gives it itself
 * @param fingerprint its key, as the user reads it ({@code ""} when unknown)
 * @param points      the account's points there at the last visit; {@code null} when they could not be read
 * @param circle      the circle it received for the identity, {@code null} when unknown
 * @param seenAt      when the visit read them, ms since the epoch
 */
public record NarthexVisit(String server, String fingerprint, @Nullable Double points, @Nullable String circle,
                           long seenAt) {

    public NarthexVisit {
        fingerprint = fingerprint == null ? "" : fingerprint;
    }

    /** What a visit just read. */
    public static NarthexVisit of(CrossingFlow.Visit visit, long now) {
        return new NarthexVisit(visit.server(), visit.fingerprint(), visit.points(), visit.entry().circle(), now);
    }
}
