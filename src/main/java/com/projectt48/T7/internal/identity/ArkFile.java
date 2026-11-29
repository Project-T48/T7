package com.projectt48.T7.internal.identity;

import com.projectt48.T7.identity.Ark;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;

/**
 * The {@link Ark} as the store keeps it: the fields of T8's {@code identity.KeptIdentity} before phase 2, name for
 * name. Plain fields for Gson.
 */
public final class ArkFile {

    private @Nullable String id;
    private long version;
    private @Nullable String card;
    private @Nullable String copy;
    private @Nullable ArrayList<String> chain;
    private @Nullable ArrayList<String> keys;
    private @Nullable String master;

    /** For Gson. */
    @SuppressWarnings("unused")
    private ArkFile() {
    }

    ArkFile(Ark ark) {
        this.id = ark.id();
        this.version = ark.version();
        this.card = ark.card();
        this.copy = ark.copy();
        this.chain = new ArrayList<>(ark.chain());
        this.keys = new ArrayList<>(ark.keys());
        this.master = ark.master();
    }

    /** The Ark, or {@code null} when the documents of keys are missing (the old {@code complete()} required them). */
    @Nullable Ark ark() {
        if (keys == null) return null;
        return new Ark(id, version, card, copy, chain, keys, master);
    }
}
