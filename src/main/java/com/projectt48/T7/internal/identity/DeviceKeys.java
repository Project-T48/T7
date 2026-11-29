package com.projectt48.T7.internal.identity;

import com.projectt48.T7.host.Journal;
import com.projectt48.T7.host.Store;
import com.projectt48.T7.identity.DeviceKey;
import com.projectt48.T7.internal.host.Journals;
import com.projectt48.T7.internal.host.Stored;
import com.projectt48.T7.part.meshDocument;
import org.jspecify.annotations.Nullable;

/** The {@link DeviceKey}: its seed in the host's store, base64url, as T8's {@code IdentityDevice} kept it. */
public final class DeviceKeys {

    private static final String TAG = "T7Identity";

    private DeviceKeys() {
    }

    /** One process makes one key: two threads asking at once get the same. */
    public static synchronized meshDocument.key of(Store store, Journal journal) {
        final Stored<String> stored = Stored.of(store, DeviceKey.STORE_KEY, String.class, journal);
        final @Nullable String kept = stored.load();
        if (kept != null) {
            try {
                return meshDocument.key.of(meshDocument.fromBase64url(kept));
            } catch (IllegalArgumentException unreadable) {
                // a file of another version: a new key replaces it
                Journals.warn(journal, TAG, "device key: the seed kept cannot be read, a new key replaces it",
                        unreadable);
            }
        }
        final meshDocument.key created = meshDocument.key.generate();
        stored.save(meshDocument.base64url(created.seed()));
        return created;
    }
}
