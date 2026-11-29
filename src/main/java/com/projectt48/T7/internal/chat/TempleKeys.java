package com.projectt48.T7.internal.chat;

import com.projectt48.T7.api.origin;
import com.projectt48.T7.chat.TempleKey;
import org.jspecify.annotations.Nullable;

/** The keys behind {@link TempleKey}. */
public final class TempleKeys {

    private TempleKeys() {
    }

    public static String server(String address) {
        return origin.canonical(address);
    }

    public static String of(@Nullable String address, String id) {
        if (address == null || address.isBlank()) return id;
        return server(address) + TempleKey.SEPARATOR + id;
    }
}
