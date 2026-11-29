package com.projectt48.T7.internal.identity;

import com.projectt48.T7.host.Journal;
import com.projectt48.T7.host.Store;
import com.projectt48.T7.identity.Ark;
import com.projectt48.T7.identity.ArkKeeper;
import com.projectt48.T7.internal.host.Stored;
import org.jspecify.annotations.Nullable;

/** The {@link ArkKeeper}, over the host's store. */
public final class ArkVault implements ArkKeeper {

    private final Stored<ArkFile> stored;

    public ArkVault(Store store, Journal journal) {
        this.stored = Stored.of(store, STORE_KEY, ArkFile.class, journal);
    }

    @Override
    public @Nullable Ark kept() {
        final @Nullable ArkFile file = stored.load();
        final @Nullable Ark ark = file == null ? null : file.ark();
        return ArkRules.complete(ark) ? ark : null;
    }

    @Override
    public void keep(@Nullable Ark ark) {
        stored.save(ark == null ? null : new ArkFile(ark));
    }
}
