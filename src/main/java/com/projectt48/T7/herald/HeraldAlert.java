package com.projectt48.T7.herald;

import com.projectt48.T6.model.modelAlert;
import com.projectt48.T7.internal.chat.TempleKeys;
import com.projectt48.T7.internal.herald.HeraldRules;
import org.jspecify.annotations.Nullable;

import java.util.Objects;

/**
 * An alert of the Herald filed in the inbox: its id (the same live and from HiF's history, so it is filed once), its
 * kind, when HiF sent it, its body (JSON, read with the T6 model of its kind) and whether the person saw it.
 *
 * <p>An alert of a favourite Temple (HiF APRES-TESTS.md §21) carries the public address of that Temple, written the
 * canonical way, and its id is keyed by (address, id) ({@code TempleKey.of}): two Temples may give the same id to two
 * alerts. Never changed once made.
 *
 * <p>T8 {@code InboxAlert} before phase 2 of HiF T8-VERS-T7.md.
 *
 * @param type   the name of its {@code enumAlertType}
 * @param server the Temple it came from, its address canonical; {@code null} for the Sanctuary
 */
public record HeraldAlert(String id, String type, long at, String body, boolean read, @Nullable String server) {

    public HeraldAlert {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(body, "body");
        server = server == null || server.isBlank() ? null : TempleKeys.server(server);
    }

    /** A verified alert of the stream or of the history of the Temple at {@code server} ({@code null}: the Sanctuary), not read yet. */
    public static HeraldAlert of(modelAlert alert, @Nullable String server) {
        return HeraldRules.of(alert, server);
    }
}
