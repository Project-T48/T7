package com.projectt48.T7.internal.chat;

import com.projectt48.T7.chat.Limbo;
import org.jspecify.annotations.Nullable;

import java.util.Set;

/**
 * What an answer of HiF to a waiting text means for Limbo, behind {@link Limbo#outcome}: recorded, wait and send it
 * again later, or refused for good.
 *
 * <p>Only a failure that can pass is waited out: the network, the server (its base, its maintenance, a proxy), the
 * session (renewed by T7, or the account logs out and Limbo goes with it), an obsolete client (an update sends it).
 * A refusal of the message itself (group left, text forbidden, invalid request) or an unknown reason is final:
 * sending it again would be refused again, and an unknown reason must not keep a text forever.
 */
public final class LimboRule {

    /** T7 and HiF reasons of a failure that can pass (T7 {@code serverResponse}, {@code transport}, the filters). */
    private static final Set<String> PASSING = Set.of(
            "network", "session", "renewalRefused", "maintenance", "obsolete",
            "connexion", "sql", "unreadable", "undecryptable", "malformed", "exception",
            // slowed by HiF's defence (Aegis): the message waits, it was not refused
            "busy");

    private LimboRule() {
    }

    public static Limbo.Outcome of(boolean recorded, @Nullable String reason) {
        if (recorded) return Limbo.Outcome.SENT;
        return passes(reason) ? Limbo.Outcome.WAIT : Limbo.Outcome.REFUSED;
    }

    /**
     * @param reason {@code null} when T7 gave none: nothing says the message was refused, so it waits (sending it
     *               again is harmless, HiF records it once)
     */
    static boolean passes(@Nullable String reason) {
        if (reason == null || PASSING.contains(reason)) return true;
        // T7 names an HTTP failure "http-" and its code: a server error, a timeout or "too many requests" pass,
        // another client error (403: the session does not act for this account) does not
        if (reason.startsWith("http-")) {
            return reason.startsWith("http-5") || reason.equals("http-408") || reason.equals("http-429");
        }
        return false;
    }
}
