package com.projectt48.T7.internal.host;

import com.projectt48.T7.host.Journal;
import com.projectt48.T7.host.Store;
import com.projectt48.T7.host.StoreOpening;
import org.jspecify.annotations.Nullable;

/**
 * The numbered format of what T7 keeps in a {@link Store} (HiF T8-VERS-T7.md, owner's choice M4 of 2026-11-26).
 *
 * <p>When a version of T7 changes what it keeps, {@link #CURRENT} goes up. At the next start, {@link #open} finds the
 * old number and erases the store instead of converting it: the host then tells the user in one sentence and asks
 * them to log in again (on Android, T8 also erases the account's other local data with {@code AccountDataPurge}).
 * The same happens with content written by a NEWER T7 (a downgrade), and with content that carries no number at all.
 */
public final class StoreFormat {

    /** The format this version of T7 writes. Raise it whenever what T7 keeps changes shape. */
    public static final int CURRENT = 1;

    /** The key that holds the number, in the store given to {@link #open}. */
    public static final String KEY = Store.FORMAT_KEY;

    private static final String TAG = "T7Store";

    private StoreFormat() {
    }

    /** Checks the format of this store, erases it when it is not {@link #CURRENT}, and writes the number. */
    public static StoreOpening open(Store store, Journal journal) {
        return open(store, journal, CURRENT);
    }

    public static StoreOpening open(Store store, Journal journal, int current) {
        final @Nullable String raw = store.read(KEY);
        final int found = parse(raw);
        if (found == current) return new StoreOpening(found, current, false);
        if (raw == null && store.keys().isEmpty()) {
            store.write(KEY, Integer.toString(current));
            Journals.info(journal, TAG, "store: empty, format " + current + " written");
            return new StoreOpening(0, current, false);
        }
        store.clear();
        store.write(KEY, Integer.toString(current));
        Journals.warn(journal, TAG, "store: format " + (raw == null ? "absent" : raw)
                + " found, " + current + " expected: the content is erased and the user logs in again", null);
        return new StoreOpening(found, current, true);
    }

    private static int parse(@Nullable String raw) {
        if (raw == null) return 0;
        try {
            final int number = Integer.parseInt(raw.trim());
            return Math.max(number, 0);
        } catch (NumberFormatException unreadable) {
            return 0;
        }
    }
}
