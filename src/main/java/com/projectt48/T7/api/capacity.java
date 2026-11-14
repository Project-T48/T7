package com.projectt48.T7.api;

import org.jspecify.annotations.Nullable;

/**
 * How full the HiF is (HiF 2.0.0-beta-35, owner 2026-11-14: a limit of users per server, from its memory, disk and
 * processors). The server has one state: as soon as one of its limits is reached (accounts, connections — one per
 * device — or disk) it is full and nothing new comes in, account or connection, with {@link #FULL}; overloaded, or
 * unable to measure itself, it answers {@link #BUSY}. A refused account or arrival by change of server: on
 * {@link #FULL} the host proposes another HiF, on {@link #BUSY} it asks to try again shortly. A refused stream is
 * closed with {@code 1013} and the reason: the host says so and tries again later
 * ({@link com.projectt48.T7.part.reconnection#refusedForNow}). Connections already open carry on; a second device of
 * a connected user is a new connection like any other. The administration of the HiF may switch the limits off.
 */
public final class capacity {

    /** This HiF is full: one of its limits is reached, nothing new comes in. */
    public static final String FULL = "server_full";
    /** This HiF is overloaded right now, or cannot measure itself: try again shortly. */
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
