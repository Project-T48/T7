package com.projectt48.T7.internal.chat;

import com.projectt48.T7.chat.LimboText;
import org.jspecify.annotations.Nullable;

/**
 * A waiting text as the store keeps it, in JSON by Gson: plain fields, no record, the same names T8 wrote before
 * the move (HiF T8-VERS-T7.md, phase 2), so that a queue written by an earlier version reads the same. The host keeps
 * these names through its shrinker (T8: {@code proguard-rules.pro}).
 */
public final class LimboFile {
    @Nullable String idGroup;
    @Nullable String idUser;
    @Nullable String idMessage;
    @Nullable String text;
    long date;
    boolean relayed;
    /** Its form (HiF FORMATS.md); absent from a queue written before T7 1.44.0: a classic text. */
    com.projectt48.T6.model.format.@Nullable modelMessageFormat format;

    /** For Gson. */
    @SuppressWarnings("unused")
    LimboFile() {
    }

    static LimboFile of(LimboText text) {
        final LimboFile file = new LimboFile();
        file.idGroup = text.idGroup();
        file.idUser = text.idUser();
        file.idMessage = text.idMessage();
        file.text = text.text();
        file.date = text.date();
        file.relayed = text.relayed();
        file.format = text.format();
        return file;
    }

    /** The text, or {@code null} when a field is missing (written by another version): it cannot be sent. */
    @Nullable LimboText text() {
        if (idGroup == null || idUser == null || idMessage == null || text == null) return null;
        return new LimboText(idGroup, idUser, idMessage, text, date, relayed, format);
    }
}
