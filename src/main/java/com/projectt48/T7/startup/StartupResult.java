package com.projectt48.T7.startup;

import org.jspecify.annotations.Nullable;

import java.util.Map;

/**
 * How the startup sequence ended (HiF T8-VERS-T7.md, phase 7).
 *
 * @param kind        where the host goes next
 * @param failures    the steps that failed, in order, with why
 * @param sessionLost the login comes because the Temple no longer knows the session (the login screen says why)
 */
public record StartupResult(Kind kind, Map<StartupStep, Failure> failures, boolean sessionLost) {

    /** Where the host goes next. */
    public enum Kind {
        /** Everything is loaded: the host starts its group services and opens. */
        READY,
        /** The Temple asks for a newer client: the update screen, nothing else loaded (APRES-TESTS.md §13). */
        OBSOLETE,
        /** No account, no session, or the Temple no longer knows the session: the login screen. */
        LOGIN,
        /** A step failed: the error window, step by step. */
        FAILED
    }

    /**
     * Why a step failed.
     *
     * @param reason the reason T7 gave the call ({@code null} for a failure of the sequence itself)
     * @param detail a technical detail worth showing (the exception of the sequence), or {@code null}
     */
    public record Failure(@Nullable String reason, @Nullable String detail) {
    }
}
