package com.projectt48.T7.internal.temple;

import com.projectt48.T7.host.Journal;
import com.projectt48.T7.internal.host.Journals;
import org.jspecify.annotations.Nullable;

/**
 * HiF refused the stream because the keys of the account are unavailable (the key lock, HiF 2.0.0-beta-83, owner's
 * choices of 2026-11-23): it could not read or store them, or a key presented did not match. HiF closes with
 * {@code 1013 keys}; the stream reconnects by itself and receives the stored keys. The state button shows
 * « dysfonctionnel : clés du compte indisponibles » until the keys come back, and the user reads one short message,
 * once, not at each try. The reason is journaled under {@link #LOGIN_TAG}.
 *
 * <p>T8 {@code client.AccountKeys} before phase 3 of HiF T8-VERS-T7.md.
 */
final class KeyLock {

    /** The reason with which HiF closes the stream (HiF {@code KeyLock.REASON}). */
    static final String REASON = "keys";
    /** The close code: « try again later ». */
    static final int CLOSE_CODE = 1013;
    /** The tag of the login journal (T8 {@code T8Login}). */
    static final String LOGIN_TAG = "T8Login";

    private final Journal journal;
    private volatile boolean refused;
    private volatile boolean told;

    KeyLock(Journal journal) {
        this.journal = journal;
    }

    /** Was this closing of the stream a refusal of the key lock? */
    static boolean refusedStream(int code, @Nullable String reason) {
        return code == CLOSE_CODE && REASON.equals(reason);
    }

    /**
     * HiF refused the stream for the keys.
     *
     * @return true the first time since the keys last came: the user is told once
     */
    synchronized boolean refused() {
        refused = true;
        Journals.warn(journal, LOGIN_TAG,
                "flux refusé par HiF : clés du compte indisponibles (1013 keys), reconnexion automatique", null);
        if (told) return false;
        told = true;
        return true;
    }

    /** The session keys arrived: the refusal is over, a later one is told again. */
    synchronized void recovered() {
        if (refused) Journals.info(journal, LOGIN_TAG, "clés du compte de nouveau disponibles");
        refused = false;
        told = false;
    }

    /** Is the stream refused for the keys right now? */
    boolean isRefused() {
        return refused;
    }
}
