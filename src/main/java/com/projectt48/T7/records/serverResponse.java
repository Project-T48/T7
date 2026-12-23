/*
 *
 */
package com.projectt48.T7.records;

import org.jspecify.annotations.Nullable;

/**
 * What a call to the server returns, once the envelope is opened.
 *
 * <p>HiF always answers in the same form: a state, and possibly data. The state is 1 when the request succeeded, 0
 * otherwise, with a reason — {@code var} for a missing parameter, {@code connexion} for an unreachable database,
 * {@code deprecated} for a withdrawn entry point. T7 returns this form as is rather than translating it into
 * exceptions: a business failure is not an incident, and the caller must be able to tell the two apart.
 *
 * @param aboutie  true if the server handled the request
 * @param motif    the failure reason, {@code null} on success
 * @param donnees  the decrypted payload, as returned by the server
 */
public record serverResponse(boolean successful, @Nullable String reason, @Nullable String data) {

    public static serverResponse success(@Nullable String data) {
        return new serverResponse(true, null, data);
    }

    public static serverResponse failure(String reason) {
        return new serverResponse(false, reason, null);
    }

    /** Reason of a call that did not reach the server — network down, host unreachable. */
    public static final String REASON_NETWORK = "network";

    /** Reason of a missing or expired session: the server answered 401. */
    public static final String REASON_SESSION = "session";

    /**
     * Reason of an answer that was read, but without the expected data: the requested model could not be taken from
     * it (missing field, form of another server version).
     */
    public static final String REASON_UNREADABLE = "unreadable";

    /**
     * Refusal of HiF: the two accounts are on either side of the Underground, or the 13th circle does not allow it (a vote,
     * a report, a purchase, a protected group: {@code chat.UndergroundRights}).
     */
    public static final String REASON_CIRCLE13 = "circle13";

    /**
     * Refusal of HiF 2.0.0-beta-147: the group is read only for everyone, its creator having entered the Underground (HiF
     * UNDERGROUND.md §6.4); {@code modelGroup.isFrozen()} says it before the call.
     */
    public static final String REASON_GROUP_FROZEN = "groupFrozen";
    /**
     * The account is in the 13th circle and the other one of the conversation did not let it write: it only reads there
     * (HiF UNDERGROUND.md §6.4, HiF 2.0.0-beta-151).
     */
    public static final String REASON_CONVERSATION_LOCKED = "conversationLocked";

    /**
     * Refusal of HiF 2.0.0-beta-144: the account is excluded from the whole HiF until the end of its last tier (HiF
     * UNDERGROUND.md §6.1); {@code clientT7.exclusion().until()} says when. A new login changes nothing before.
     */
    public static final String REASON_EXCLUDED = "excluded";

    /**
     * Refusal of HiF 2.0.0-beta-115 (Aegis, HiF DEFENSE.md): too many searches or group creations in a short time from
     * this account; the host says « try again in a moment ». A request between two accounts gives instead the outcome
     * {@code busy} with its {@code retryAt}. Since HiF 2.0.0-beta-119 also any call over the limit of every call of an
     * account (or of an address before a session): HTTP 429 whose body is {@code busy}.
     */
    public static final String REASON_BUSY = "busy";

    /**
     * Reason of an answer the client could not decrypt: encryption or model libraries incompatible between the client
     * and the server, or an answer that does not come from HiF (a proxy's error page).
     */
    public static final String REASON_UNDECRYPTABLE = "undecryptable";

    /**
     * Reason of a call that reached another server than the one meant: HiF answered 421, its public address is not the
     * one the host gave ({@code clientT7.origin()}; HiF APRES-TESTS.md §20).
     */
    public static final String REASON_WRONG_SERVER = "wrongServer";

    /** Reason of a decrypted answer that does not have HiF's form ({@code T8_value} and its {@code StateRequest}). */
    public static final String REASON_MALFORMED = "malformed";
}
