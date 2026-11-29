package com.projectt48.T7.host;

import com.projectt48.T7.internal.host.MemoryStore;
import com.projectt48.T7.internal.host.StoreFormat;
import org.jspecify.annotations.Nullable;

import java.util.Set;

/**
 * What must survive a restart of the client: the groups, keys, drafts, the Limbo, the Herald inbox… (HiF
 * T8-VERS-T7.md, phase 0).
 *
 * <p>A plain map of strings that the host keeps on disk: SharedPreferences or files on Android, anything elsewhere.
 * T7 decides the keys and the content; the host only keeps them.
 *
 * <p>The format of what T7 keeps is numbered: when a version of T7 changes it, the old content is erased and the user
 * logs in again (owner's choice M4 of 2026-11-26), rather than being converted. The host checks it once, at start,
 * before anything reads the store ({@link #openFormat}, phase 8 of HiF T8-VERS-T7.md).
 *
 * <p>Secrets do not belong here: the session and device tokens stay in {@code sessionStorage}.
 *
 * <p>Implementations must be safe to call from several threads at once.
 */
public interface Store {

    /** The key under which the number of the format is kept: the host gives it a place like any other key. */
    String FORMAT_KEY = "t7.format";

    /** The value kept under this key, or {@code null} when there is none. */
    @Nullable String read(String key);

    /** Keeps this value under this key; {@code null} removes the key. */
    void write(String key, @Nullable String value);

    /** Every key kept, at the time of the call. */
    Set<String> keys();

    /** Removes every key; a host may do it faster than key by key. */
    default void clear() {
        for (String key : keys()) write(key, null);
    }

    /** A store kept in memory only: for tests, and for hosts that keep nothing between two starts. */
    static Store inMemory() {
        return new MemoryStore();
    }

    /**
     * Checks the number of the format this store was written in, once, at start (M4). Another number — older, newer or
     * absent while the store holds something — erases the store and writes the current number: the host then erases
     * the account's other local data and asks the user to log in again. An empty store only receives the number.
     */
    static StoreOpening openFormat(Store store, Journal journal) {
        return StoreFormat.open(store, journal);
    }
}
