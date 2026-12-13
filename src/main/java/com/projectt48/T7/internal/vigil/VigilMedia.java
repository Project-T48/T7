package com.projectt48.T7.internal.vigil;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.projectt48.T6.model.mesh.modelMeshMessage;
import org.jspecify.annotations.Nullable;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;

/**
 * The media of a Vigil, from phone to phone (owner, 2026-12-13: « Téléphone à téléphone »): a photo or a short sound.
 * HiF keeps nothing of them; the relay of HiF carries them only when two phones do not reach each other, within its
 * flow per allocation (HiF SANS-SERVEUR.md §5: the relay bounds itself, a full HiF refuses new allocations).
 *
 * <p>A media is a message of its own, of kind {@value #KIND}, signed by the device of its author like the texts: its
 * body names the type, the size and the SHA-256 of the bytes. The bytes travel apart, in pieces, over the data channel,
 * asked by the member who lacks them ({@code want}); they are kept only when their digest is the signed one, so a member
 * who passes them on cannot change them.
 */
public final class VigilMedia {

    /** The kind of a media message ({@link modelMeshMessage#kind()}). */
    public static final String KIND = "media";
    /** A photo, compressed by the host. */
    public static final String IMAGE = "image";
    /** A short sound, compressed by the host. */
    public static final String SOUND = "sound";
    /**
     * The largest media by default: a compressed photo or about a minute of sound. Each HiF chooses its own (owner,
     * 2026-12-13: « permet aux instances HiF de sélectionner ce réglage », section {@code contents}), told with its keys
     * and its relay; the author's phone follows it.
     */
    public static final int MAX_BYTES = 512 * 1024;
    /**
     * The largest media a phone takes from another, whatever the instance says: a HiF that raised its size reaches the
     * phones that did not hear it yet, and a message refused would leave a hole in its author's numbers.
     */
    public static final int HARD_MAX_BYTES = 4096 * 1024;
    /** The bytes of one piece on the data channel (16 KB once in base64: what every WebRTC carries in one message). */
    public static final int PIECE = 12 * 1024;

    private VigilMedia() {
    }

    /** What the body of a media message says. */
    public record Media(String type, String mime, int size, String sha256) {

        /** The number of pieces of the bytes. */
        public int pieces() {
            return Math.max(1, (size + PIECE - 1) / PIECE);
        }
    }

    /** The body of a media message for these bytes. */
    public static String body(String type, String mime, byte[] bytes) {
        final JsonObject body = new JsonObject();
        body.addProperty("type", type);
        body.addProperty("mime", mime);
        body.addProperty("size", bytes.length);
        body.addProperty("sha256", digest(bytes));
        return body.toString();
    }

    /** What the body of a media message says, or {@code null} when it cannot be read or is not allowed. */
    public static @Nullable Media read(@Nullable String body) {
        if (body == null) return null;
        try {
            final JsonObject object = JsonParser.parseString(body).getAsJsonObject();
            final Media media = new Media(object.get("type").getAsString(), object.get("mime").getAsString(),
                    object.get("size").getAsInt(), object.get("sha256").getAsString());
            return allowed(media.type(), media.mime(), media.size(), HARD_MAX_BYTES) && media.sha256().length() == 43
                    ? media : null;
        } catch (RuntimeException unreadable) {
            return null;
        }
    }

    /** Is a media of this type, this format and this size one a Vigil carries, {@code max} bytes at most? */
    public static boolean allowed(@Nullable String type, @Nullable String mime, int size, int max) {
        if (size < 1 || size > Math.min(max, HARD_MAX_BYTES) || mime == null) return false;
        if (IMAGE.equals(type)) return mime.startsWith("image/");
        if (SOUND.equals(type)) return mime.startsWith("audio/");
        return false;
    }

    /** Is this message a media message a member could have sent? */
    public static boolean valid(modelMeshMessage message) {
        return KIND.equals(message.kind()) && read(message.body()) != null;
    }

    /** Are these bytes the ones the media message signed? */
    public static boolean matches(Media media, byte[] bytes) {
        return bytes.length == media.size() && digest(bytes).equals(media.sha256());
    }

    /** The SHA-256 of the bytes, base64url without padding. */
    public static String digest(byte[] bytes) {
        try {
            return Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
