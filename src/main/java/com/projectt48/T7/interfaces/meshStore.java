package com.projectt48.T7.interfaces;

import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Map;

/**
 * Where the host keeps the serverless groups of this device (HiF SANS-SERVEUR.md): HiF keeps nothing of them, so the
 * phones do. The host decides how: the device seed must be kept encrypted at rest (it signs for the account), the rest
 * as the host keeps its messages. Calls come on any thread; T7 does not call two methods at once.
 */
public interface meshStore {

    /** The seed of the device key (32 bytes), or {@code null} before the first group. */
    byte @Nullable [] deviceSeed();

    void deviceSeed(byte[] seed);

    /** HiF's certificate of the device key (a compact JWS), or {@code null}. */
    @Nullable String certificate();

    void certificate(String certificate);

    /** The public keys of HiF that T7 already knows, by kid (base64url). */
    Map<String, String> serverKeys();

    void serverKeys(Map<String, String> keys);

    /** The highest charter of each group this device holds (compact JWS). */
    List<String> charters();

    /** Keeps the charter of a group, replacing the previous revision. */
    void charter(String group, String charter);

    /** Forgets a group: its charter, its messages, its name. */
    void forget(String group);

    /**
     * Keeps a message of a group, unless it is already there (same author, same number).
     *
     * @param message     the signed message (compact JWS)
     * @param certificate the certificate of its author's device key, which vouches for the signature
     * @return false when it was already kept
     */
    boolean message(String group, String author, long seq, String message, String certificate);

    /** The messages of one author after this number, in order: each as {message, certificate}. */
    List<String[]> messagesAfter(String group, String author, long seq);

    /**
     * For each author of a group, the highest number up to which every message is kept (1, 2… without a hole): what
     * this device asks for when it catches up.
     */
    Map<String, Long> held(String group);

    /**
     * Keeps the bytes of a media message (owner, 2026-12-13: phone to phone), checked against its signed digest; they
     * go with the message (30 days, {@link #forget}). Nothing by default: a host that keeps no media shows none.
     */
    default void media(String group, String author, long seq, byte[] bytes) {
    }

    /** The bytes of a media message, or {@code null} when this device does not hold them. */
    default byte @Nullable [] media(String group, String author, long seq) {
        return null;
    }
}
