/*
 *
 */
package com.projectt48.T7.records;

import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * Where a login through T10-rest stands: T10 does not answer yes or no, but with a <em>state</em> the client must
 * read to know what to do next.
 *
 * <ul>
 *   <li>{@link Kind#OPEN}: the session is open, its token is already stored in the
 *       {@code sessionStorage}; nothing else to do;</li>
 *   <li>{@link Kind#OTP_REQUIRED}: ask for the second factor code, then
 *       {@code restAccounts.verifyOtp(pendingId, code)};</li>
 *   <li>{@link Kind#BROWSER}: a step only a browser can do (rescue keys of a first login, captcha,
 *       expired password, passkey). Show the person {@code code} and {@code verificationUri} (or
 *       {@code verificationUriComplete}, which already carries the code), then query
 *       {@code restAccounts.poll(pollId)} every {@code intervalSeconds} seconds;</li>
 *   <li>{@link Kind#CONTINUE}: the step is done in the browser; call
 *       {@code restAccounts.login(email, password, pendingId)} again to finish;</li>
 *   <li>{@link Kind#PENDING} and {@link Kind#SLOW_DOWN}: (answer of {@code poll}) the step is not done yet,
 *       query again after {@code intervalSeconds}; {@code SLOW_DOWN} asks for a longer delay;</li>
 *   <li>{@link Kind#EXPIRED}: the code has expired (10 minutes); start the login again;</li>
 *   <li>{@link Kind#ORDERS}: (T10-rest 0.0.171) orders are waiting for the account before the session opens. If
 *       {@code keys}: {@code restAccounts.backupKeys(pendingId)}, show them, then
 *       {@code restAccounts.keysNoted(pendingId)}; for each order of {@code offered} ({@code exportData},
 *       an erasure): {@code export}, {@code erase} or {@code withdraw}; finally
 *       {@code restAccounts.ordersDone(pendingId)}, which returns the next state. {@code code} and
 *       {@code verificationUri}, if they are there, let everything be done in a browser instead
 *       ({@code poll(pollId)});</li>
 *   <li>{@link Kind#ERASED}: the account has just been erased by a confirmed order ({@code order}); the login
 *       stops there;</li>
 *   <li>{@link Kind#FAILED}: refusal or failure, {@code failure} gives the reason, in the words of
 *       {@code accounts.login}: {@code invalid}, {@code locked}, {@code blocked}, {@code loginDisabled},
 *       {@code awaitingValidation}, {@code linkRequired}, {@code network}, {@code session}, {@code
 *       unreadable}...</li>
 * </ul>
 */
public record loginStep(Kind kind,
                        @Nullable String pendingId,
                        @Nullable String pollId,
                        @Nullable String code,
                        @Nullable String verificationUri,
                        @Nullable String verificationUriComplete,
                        int intervalSeconds,
                        @Nullable String failure,
                        boolean keys,
                        List<String> offered,
                        @Nullable String order) {

    public loginStep {
        offered = offered == null ? List.of() : List.copyOf(offered);
    }

    /** A state without a pending order. */
    public loginStep(Kind kind, @Nullable String pendingId, @Nullable String pollId, @Nullable String code,
                     @Nullable String verificationUri, @Nullable String verificationUriComplete, int intervalSeconds,
                     @Nullable String failure) {
        this(kind, pendingId, pollId, code, verificationUri, verificationUriComplete, intervalSeconds, failure,
                false, List.of(), null);
    }

    /** The state of a login, in T10-rest's words. */
    public enum Kind {
        OPEN, OTP_REQUIRED, BROWSER, CONTINUE, ORDERS, ERASED, PENDING, SLOW_DOWN, EXPIRED, FAILED
    }

    /** The polling interval when the server gives none. */
    public static final int DEFAULT_INTERVAL_SECONDS = 5;

    public static loginStep of(Kind kind) {
        return new loginStep(kind, null, null, null, null, null, 0, null);
    }

    public static loginStep failed(@Nullable String reason) {
        return new loginStep(Kind.FAILED, null, null, null, null, null, 0, reason != null ? reason : "unknown");
    }

    public boolean open() {
        return kind == Kind.OPEN;
    }

    public boolean failed() {
        return kind == Kind.FAILED;
    }
}
