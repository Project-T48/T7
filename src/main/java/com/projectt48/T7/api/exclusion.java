package com.projectt48.T7.api;

import com.projectt48.T7.internal.net.ExclusionWatch;
import com.projectt48.T7.records.serverResponse;

/**
 * The exclusion of the account from this HiF (HiF 2.0.0-beta-144, UNDERGROUND.md §6.1): the account reached the last
 * tier, the 13th circle, on a HiF that turned the system of the banished off. Every call then fails with
 * {@link #REASON} and the stream is closed for good; T7 treats it as a session lost
 * ({@code Startup.sessionLost}): the login is what to offer, and {@link #until()} is what to say there.
 */
public final class exclusion {

    /** The reason of a call refused because the account is excluded. */
    public static final String REASON = serverResponse.REASON_EXCLUDED;

    private final ExclusionWatch watch;

    exclusion(ExclusionWatch watch) {
        this.watch = watch;
    }

    /**
     * When the exclusion ends, in milliseconds since the epoch, as this HiF last said it; 0 when the account is not
     * excluded, or once that time is past.
     */
    public long until() {
        return watch.until();
    }
}
