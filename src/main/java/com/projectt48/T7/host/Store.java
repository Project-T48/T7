package com.projectt48.T7.host;

import org.jspecify.annotations.Nullable;

import java.util.Set;

/**
 * What must survive a restart of the client: the groups, keys, drafts, the Limbo, the Herald inbox… (HiF
 * T8-VERS-T7.md, phase 0).
 *
 * <p>A plain map of strings that the host keeps on disk: SharedPreferences or files on Android, anything elsewhere.
 * T7 decides the keys and the content (JSON through {@link Stored}); the host only keeps them. {@link MemoryStore}
 * keeps them in memory, for tests and for hosts that keep nothing.
 *
 * <p>The format of what T7 keeps is numbered ({@link StoreFormat}): when a version of T7 changes it, the old content is
 * erased and the user logs in again (owner's choice M4 of 2026-11-26), rather than being converted.
 *
 * <p>Secrets do not belong here: the session and device tokens stay in {@code sessionStorage}.
 *
 * <p>Implementations must be safe to call from several threads at once.
 */
public interface Store {

    /** The value kept under this key, or {@code null} when there is none. */
    @Nullable String read(String key);

    /** Keeps this value under this key; {@code null} removes the key. */
    void write(String key, @Nullable String value);

    /** Every key kept, at the time of the call. */
    Set<String> keys();

    /** Removes every key this store holds. */
    default void clear() {
        for (String key : keys()) write(key, null);
    }

    /**
     * The part of this store whose keys start with {@code prefix}, seen as a store of its own: one per Temple, for
     * instance. Clearing it removes only its keys.
     *
     * @param prefix a non-empty prefix; a separator ({@code "."}) is added after it
     */
    default Store within(String prefix) {
        return new ScopedStore(this, prefix);
    }
}
