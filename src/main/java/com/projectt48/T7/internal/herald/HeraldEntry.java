package com.projectt48.T7.internal.herald;

import com.projectt48.T7.herald.HeraldAlert;
import org.jspecify.annotations.Nullable;

/**
 * One alert as the store keeps it: the fields of T8's {@code InboxAlert} before phase 2, name for name, so a file
 * written then reads the same. Plain fields for Gson.
 */
public final class HeraldEntry {

    private @Nullable String id;
    private @Nullable String type;
    private long at;
    private @Nullable String body;
    private boolean read;
    /** The public address of the Temple it came from, canonical; {@code null} for the Sanctuary. */
    private @Nullable String server;

    /** For Gson. */
    @SuppressWarnings("unused")
    private HeraldEntry() {
    }

    private HeraldEntry(HeraldAlert alert) {
        this.id = alert.id();
        this.type = alert.type();
        this.at = alert.at();
        this.body = alert.body();
        this.read = alert.read();
        this.server = alert.server();
    }

    static HeraldEntry of(HeraldAlert alert) {
        return new HeraldEntry(alert);
    }

    /** The alert; {@code null} for an entry written by another version that lacks a field. */
    @Nullable HeraldAlert alert() {
        final String id = this.id;
        final String type = this.type;
        final String body = this.body;
        if (id == null || type == null || body == null) return null;
        return new HeraldAlert(id, type, at, body, read, server);
    }
}
