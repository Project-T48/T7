package com.projectt48.T7.internal.vigil;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.projectt48.T6.model.mesh.modelMeshMessage;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The edits of the texts of a Vigil (owner, 2026-12-13: « Modifier + historique »). An edit is a message of its own,
 * of kind {@value #KIND}, signed by the device of the author like any other and caught up like the others; its body
 * names the number of the text it replaces and the new text. An edit only ever applies to a text of <em>its own
 * author</em> (same account, the number it names): nobody can change another's text, even by passing on a forged
 * edit, since the signature of the edit is its author's. The text and every edit stay kept: the sheet of a message
 * shows them all.
 */
public final class VigilEdits {

    /** The kind of an edit ({@link modelMeshMessage#kind()}). */
    public static final String KIND = "edit";

    private VigilEdits() {
    }

    /** What an edit says: the number of the text it replaces, at its author, and the new text. */
    public record Edit(long seq, String text) {
    }

    /** The body of an edit of the text {@code seq}. */
    public static String body(long seq, String text) {
        final JsonObject body = new JsonObject();
        body.addProperty("seq", seq);
        body.addProperty("text", text);
        return body.toString();
    }

    /** What the body of an edit says, or {@code null} when it cannot be read. */
    public static @Nullable Edit read(@Nullable String body) {
        if (body == null) return null;
        try {
            final JsonObject object = JsonParser.parseString(body).getAsJsonObject();
            final long seq = object.get("seq").getAsLong();
            final String text = object.get("text").getAsString();
            return seq < 1 || text.isEmpty() ? null : new Edit(seq, text);
        } catch (RuntimeException unreadable) {
            return null;
        }
    }

    /** Is this message an edit its author could have made: a later number than the text it replaces? */
    public static boolean valid(modelMeshMessage message) {
        final @Nullable Edit edit = read(message.body());
        return edit != null && edit.seq() < message.seq();
    }

    /**
     * The texts and the media of a timeline as they read now, oldest first: each text with its last edit, at its own
     * place and date.
     */
    public static List<modelMeshMessage> current(List<modelMeshMessage> timeline) {
        // the last edit is the one of the highest number at its author, whatever the dates of the phones say
        final Map<String, String> last = new HashMap<>();
        final Map<String, Long> lastSeq = new HashMap<>();
        for (modelMeshMessage message : timeline) {
            if (!KIND.equals(message.kind()) || !valid(message)) continue;
            final Edit edit = read(message.body());
            if (edit == null) continue;
            final String key = key(message.author(), edit.seq());
            if (lastSeq.getOrDefault(key, 0L) >= message.seq()) continue;
            lastSeq.put(key, message.seq());
            last.put(key, edit.text());
        }
        final List<modelMeshMessage> texts = new ArrayList<>();
        for (modelMeshMessage message : timeline) {
            // the media are in the list as they came: an edit changes texts only
            if (VigilMedia.valid(message)) {
                texts.add(message);
                continue;
            }
            if (!modelMeshMessage.TEXT.equals(message.kind())) continue;
            final @Nullable String edited = last.get(key(message.author(), message.seq()));
            texts.add(edited == null ? message : new modelMeshMessage(message.group(), message.author(),
                    message.seq(), message.kind(), edited, message.iat()));
        }
        return texts;
    }

    /**
     * Every version of the text {@code seq} of {@code author}, oldest first: the text as written, then each edit with its
     * own date (as {@link modelMeshMessage#TEXT} messages of the same number). Empty when the text is not kept.
     */
    public static List<modelMeshMessage> history(List<modelMeshMessage> timeline, String author, long seq) {
        final List<modelMeshMessage> versions = new ArrayList<>();
        for (modelMeshMessage message : timeline) {
            if (!author.equals(message.author())) continue;
            if (modelMeshMessage.TEXT.equals(message.kind()) && message.seq() == seq) versions.add(0, message);
        }
        if (versions.isEmpty()) return versions;
        final modelMeshMessage original = versions.get(0);
        // edits come in the order of their numbers at the author, whatever their dates say
        final List<modelMeshMessage> edits = new ArrayList<>();
        for (modelMeshMessage message : timeline) {
            if (!author.equals(message.author()) || !KIND.equals(message.kind()) || !valid(message)) continue;
            final Edit edit = read(message.body());
            if (edit != null && edit.seq() == seq) edits.add(message);
        }
        edits.sort((a, b) -> Long.compare(a.seq(), b.seq()));
        final List<modelMeshMessage> all = new ArrayList<>();
        all.add(original);
        for (modelMeshMessage message : edits) {
            final Edit edit = read(message.body());
            if (edit != null) {
                all.add(new modelMeshMessage(original.group(), author, seq, modelMeshMessage.TEXT, edit.text(),
                        message.iat()));
            }
        }
        return all;
    }

    private static String key(String author, long seq) {
        return author + "\n" + seq;
    }
}
