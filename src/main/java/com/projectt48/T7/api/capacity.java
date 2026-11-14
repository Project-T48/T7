package com.projectt48.T7.api;

import org.jspecify.annotations.Nullable;

/**
 * How full the HiF is (HiF 2.0.0-beta-34, owner 2026-11-14: a limit of users per server, from its memory, disk and
 * processors). A full HiF refuses a new account, or the arrival of an identity by change of server, with
 * {@link #FULL}: the host proposes another HiF. It refuses a new stream by closing it with {@code 1013} and
 * {@link #FULL} (no room for one more connected user) or {@link #BUSY} (the machine is overloaded right now): the
 * host says so and tries again later ({@link com.projectt48.T7.part.reconnection#refusedForNow}). A user already
 * connected on another device is always let in.
 */
public final class capacity {

    /** This HiF takes no more accounts, or no more connected users. */
    public static final String FULL = "server_full";
    /** This HiF is overloaded right now: a new stream waits a little. */
    public static final String BUSY = "server_busy";
    /** The close code with which HiF refuses a stream for its capacity. */
    public static final int CLOSE_CODE = 1013;

    private capacity() {
    }

    /** Was this closing of the stream a refusal for the capacity (full or overloaded)? */
    public static boolean refusedStream(int code, @Nullable String reason) {
        return code == CLOSE_CODE && (FULL.equals(reason) || BUSY.equals(reason));
    }

    /** Is this failure of a call (an account creation, an arrival) a full HiF? */
    public static boolean full(@Nullable String reason) {
        return FULL.equals(reason);
    }
}
