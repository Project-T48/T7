package com.projectt48.T7.internal.vigil;

import com.projectt48.T6.model.mesh.modelMeshMessage;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/** The media of a Vigil, phone to phone (owner, 2026-12-13). */
public class VigilMediaTest {

    @Test
    public void theBodyNamesTypeSizeAndDigestOfTheBytes() {
        final byte[] bytes = new byte[VigilMedia.PIECE + 1];
        final VigilMedia.Media media = VigilMedia.read(VigilMedia.body(VigilMedia.IMAGE, "image/jpeg", bytes));
        assertNotNull(media);
        assertEquals(VigilMedia.PIECE + 1, media.size());
        assertEquals(2, media.pieces());
        assertTrue(VigilMedia.matches(media, bytes));
        bytes[0] = 1;
        assertFalse("other bytes, another digest", VigilMedia.matches(media, bytes));
    }

    @Test
    public void onlyPhotosAndSoundsOfAllowedSizesAreCarried() {
        final int max = VigilMedia.MAX_BYTES;
        assertTrue(VigilMedia.allowed(VigilMedia.SOUND, "audio/mp4", 1000, max));
        assertFalse(VigilMedia.allowed("video", "video/mp4", 1000, max));
        assertFalse(VigilMedia.allowed(VigilMedia.IMAGE, "audio/mp4", 1000, max));
        assertFalse(VigilMedia.allowed(VigilMedia.IMAGE, "image/png", 0, max));
        assertFalse(VigilMedia.allowed(VigilMedia.IMAGE, "image/png", max + 1, max));
        assertFalse("never above the hard ceiling", VigilMedia.allowed(VigilMedia.IMAGE, "image/png",
                VigilMedia.HARD_MAX_BYTES + 1, Integer.MAX_VALUE));
        // a phone takes from another up to the hard ceiling: a HiF that raised its size reaches it before others
        assertNotNull(VigilMedia.read(VigilMedia.body(VigilMedia.IMAGE, "image/png", new byte[max + 1])));
        assertNull(VigilMedia.read("{\"type\":\"image\",\"mime\":\"image/png\",\"size\":10,\"sha256\":\"court\"}"));
        assertNull(VigilMedia.read("pas du json"));
    }

    @Test
    public void aMediaIsListedWithTheTextsAndNoEditChangesIt() {
        final String body = VigilMedia.body(VigilMedia.IMAGE, "image/png", new byte[]{1});
        final var timeline = java.util.List.of(
                new modelMeshMessage("g", "bob", 1, VigilMedia.KIND, body, 10),
                new modelMeshMessage("g", "bob", 2, VigilEdits.KIND, VigilEdits.body(1, "pirate"), 20));
        final var current = VigilEdits.current(timeline);
        assertEquals(1, current.size());
        assertEquals(body, current.get(0).body());
    }
}
