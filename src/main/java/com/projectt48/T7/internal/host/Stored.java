package com.projectt48.T7.internal.host;

import com.google.gson.Gson;
import com.projectt48.T7.host.Journal;
import com.projectt48.T7.host.Store;
import com.google.gson.JsonParseException;
import org.jspecify.annotations.Nullable;

import java.lang.reflect.Type;

/**
 * One typed value kept in a {@link Store} under one key, as JSON.
 *
 * <p>It replaces the small {@code Store} interfaces that each of T8's classes declared for itself ({@code Outbox.Store},
 * {@code AlertInbox.Store}…) and the Gson code that each {@code App…} class wrote around SharedPreferences.
 *
 * <p>A value that cannot be read back (written by a broken version, cut by a crash) reads as absent and is
 * journaled; the next {@link #save} replaces it.
 *
 * <p>A type read by Gson must live in a package opened to {@code com.google.gson} (see {@code module-info}).
 *
 * @param <T> the type of the value
 */
public final class Stored<T> {

    private static final String TAG = "T7Store";
    private static final Gson GSON = new Gson();

    private final Store store;
    private final String key;
    private final Type type;
    private final Journal journal;

    private Stored(Store store, String key, Type type, Journal journal) {
        this.store = store;
        this.key = key;
        this.type = type;
        this.journal = journal;
    }

    /** A value of a plain type. */
    public static <T> Stored<T> of(Store store, String key, Class<T> type, Journal journal) {
        return new Stored<>(store, key, type, journal);
    }

    /** A value of a generic type ({@code List<…>}, given by a Gson {@code TypeToken}). */
    public static <T> Stored<T> of(Store store, String key, Type type, Journal journal) {
        return new Stored<>(store, key, type, journal);
    }

    /** The value kept, or {@code null} when there is none or it cannot be read. */
    public @Nullable T load() {
        final @Nullable String json = store.read(key);
        if (json == null) return null;
        try {
            return GSON.fromJson(json, type);
        } catch (JsonParseException | IllegalStateException | ClassCastException unreadable) {
            Journals.warn(journal, TAG,
                    "store: the value of « " + key + " » cannot be read, it counts as absent", unreadable);
            return null;
        }
    }

    /** Keeps this value; {@code null} removes it. */
    public void save(@Nullable T value) {
        store.write(key, value == null ? null : GSON.toJson(value, type));
    }

    /** Removes the value. */
    public void remove() {
        store.write(key, null);
    }
}
