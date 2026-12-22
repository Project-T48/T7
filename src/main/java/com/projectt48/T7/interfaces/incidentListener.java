package com.projectt48.T7.interfaces;

import org.jspecify.annotations.Nullable;

/**
 * Receives each call to the server that did not succeed for a technical reason: network, HTTP code, answer that
 * cannot be decrypted or of an unexpected form. The reason returned to the caller ({@code result.reason()}) stays a
 * short code; the detail (the exception's message, the code received) only arrives here, for the host's log.
 *
 * <p>The server's ordinary refusals (an email already taken, a missing parameter) are not incidents and do not go
 * through here. A lost session is one, wherever it comes from (a 401 with HiF's reason and how the renewal went, or a
 * servlet answering {@code session}), and so is every refusal of T10-rest ({@code restAccounts.incidents}): HiF
 * JOURNAL-CONNEXION.md lists them.
 */
@FunctionalInterface
public interface incidentListener {

    /**
     * @param path   the entry point called, {@code selectVersion} for instance
     * @param reason the reason returned to the caller ({@code network}, {@code http-502}, {@code undecryptable},
     *         {@code malformed})
     * @param detail what more is known: the exception's message, without user data
     */
    void incident(String path, String reason, @Nullable String detail);
}
