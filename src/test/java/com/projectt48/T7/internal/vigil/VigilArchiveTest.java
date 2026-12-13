package com.projectt48.T7.internal.vigil;

import com.projectt48.T6.enums.enumIdentityDocument;
import com.projectt48.T6.model.mesh.modelMeshMessage;
import com.projectt48.T7.host.Journal;
import com.projectt48.T7.part.meshDocument;
import com.projectt48.T7.testkit.FakeClock;
import com.projectt48.T7.testkit.RecordingJournal;
import com.projectt48.T7.vigil.VigilFiles;
import org.jspecify.annotations.Nullable;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * The Vigils of one account on this device (T8's MeshFiles before phase 9 of HiF T8-VERS-T7.md): the same files, the
 * seed sealed by the host, the messages kept 30 days with a floor per author.
 */
public class VigilArchiveTest {

    private static final long DAY = 24 * 3600 * 1000L;
    private static final meshDocument.key ADA = meshDocument.key.generate();

    private File root;
    private final FakeClock clock = new FakeClock(100 * DAY);
    private final RecordingJournal journal = new RecordingJournal();

    /** Seals by reversing, and refuses to open what it did not seal. */
    private static final VigilFiles.Sealer SEALER = new VigilFiles.Sealer() {
        @Override
        public String seal(String plain, String label) {
            return label + ":" + new StringBuilder(plain).reverse();
        }

        @Override
        public @Nullable String open(String sealed, String label) {
            if (!sealed.startsWith(label + ":")) return null;
            return new StringBuilder(sealed.substring(label.length() + 1)).reverse().toString();
        }
    };

    @Before
    public void folder() throws IOException {
        root = Files.createTempDirectory("vigil").toFile();
    }

    @After
    public void clean() {
        VigilFiles.eraseAll(root, Journal.SILENT);
        root.delete();
    }

    private VigilFiles files(String idUser) {
        return VigilFiles.create(root, idUser, SEALER, clock, journal);
    }

    private static String message(String group, long seq, String kind, String body, long iat) {
        return meshDocument.sign(enumIdentityDocument.meshMessage, ADA,
                new modelMeshMessage(group, "ada", seq, kind, body, iat)).compact();
    }

    @Test
    public void theSeedIsSealedByTheHostAndANewSeedForgetsTheCertificate() throws IOException {
        final VigilFiles files = files("ada@hif");
        assertNull(files.deviceSeed());
        files.certificate("cert-1");
        files.deviceSeed(new byte[]{1, 2, 3});
        assertArrayEquals(new byte[]{1, 2, 3}, files.deviceSeed());
        assertNull("another key: the old certificate certifies another key", files.certificate());

        final File state = new File(root.listFiles()[0], "state.json");
        final String json = new String(Files.readAllBytes(state.toPath()), StandardCharsets.UTF_8);
        assertTrue("sealed at rest, never in clear", json.contains("\"seed\":\"mesh.device:"));
        assertFalse(json.contains("AQID"));
    }

    @Test
    public void whatIsKeptSurvivesARestart() {
        final VigilFiles files = files("ada");
        files.certificate("cert");
        files.serverKeys(Map.of("kid1", "key1"));
        files.charter("g1", "charter-1");
        files.charter("g1", "charter-2");
        files.charter("g2", "charter-3");

        final VigilFiles again = files("ada");
        assertEquals("cert", again.certificate());
        assertEquals(Map.of("kid1", "key1"), again.serverKeys());
        assertEquals("the highest revision replaces the previous one", List.of("charter-2", "charter-3"),
                again.charters());
    }

    @Test
    public void aMessageIsKeptOnceAndTheHeldNumbersHaveNoHole() {
        final VigilFiles files = files("ada");
        assertTrue(files.message("g1", "ada", 1, message("g1", 1, modelMeshMessage.TEXT, "one", clock.now()), "c"));
        assertFalse("already kept", files.message("g1", "ada", 1, "other", "c"));
        assertTrue(files.message("g1", "ada", 3, message("g1", 3, modelMeshMessage.TEXT, "three", clock.now()), "c"));
        assertEquals(Map.of("ada", 1L), files.held("g1"));
        assertEquals(1, files.messagesAfter("g1", "ada", 1).size());
        assertEquals("c", files.messagesAfter("g1", "ada", 0).get(0)[1]);
        assertTrue(files.messagesAfter("g1", "bob", 0).isEmpty());
    }

    @Test
    public void theTimelineShowsTheTextsAndNamesInOrder() {
        final VigilFiles files = files("ada");
        files.message("g1", "ada", 2, message("g1", 2, modelMeshMessage.NAME, "Les amis", clock.now() + 5), "c");
        files.message("g1", "ada", 1, message("g1", 1, modelMeshMessage.TEXT, "salut", clock.now()), "c");
        files.message("g1", "ada", 3, "not a document", "c");
        final List<modelMeshMessage> timeline = files("ada").timeline("g1");
        assertEquals(List.of("salut", "Les amis"), timeline.stream().map(modelMeshMessage::body).toList());
    }

    @Test
    public void aMessageOlderThan30DaysIsDroppedAndItsFloorRises() {
        final VigilFiles files = files("ada");
        files.message("g1", "ada", 1, message("g1", 1, modelMeshMessage.TEXT, "old", clock.now()), "c");
        files.message("g1", "ada", 2, message("g1", 2, modelMeshMessage.TEXT, "new", clock.now() + 20 * DAY), "c");
        clock.advance(31 * DAY);

        final VigilFiles later = files("ada");
        assertEquals(List.of("new"), later.timeline("g1").stream().map(modelMeshMessage::body).toList());
        assertEquals(Map.of("ada", 2L), later.held("g1"));
        assertFalse("below the floor: not taken again at the next catching up",
                later.message("g1", "ada", 1, message("g1", 1, modelMeshMessage.TEXT, "old", 0), "c"));
    }

    @Test
    public void aForgottenGroupLosesItsCharterAndMessages() {
        final VigilFiles files = files("ada");
        files.charter("g1", "charter");
        files.message("g1", "ada", 1, message("g1", 1, modelMeshMessage.TEXT, "one", clock.now()), "c");
        files.forget("g1");
        assertTrue(files.charters().isEmpty());
        assertTrue(files("ada").timeline("g1").isEmpty());
    }

    @Test
    public void theFilesT8WroteAreReadAsTheyAre() throws IOException {
        // the folder and the JSON of T8's MeshFiles (org.json): floors, authors, [message, certificate, iat]
        final String idUser = "ada";
        final File dir = new File(root, "mesh-" + Integer.toHexString(idUser.hashCode()) + "-ada");
        assertTrue(dir.mkdirs());
        final String compact = message("g1", 4, modelMeshMessage.TEXT, "kept", clock.now());
        Files.write(new File(dir, "state.json").toPath(),
                "{\"certificate\":\"cert\",\"charters\":{\"g1\":\"ch\"},\"keys\":{\"k\":\"v\"}}"
                        .getBytes(StandardCharsets.UTF_8));
        Files.write(new File(dir, "msg-g1.json").toPath(), ("{\"floors\":{\"ada\":3},\"authors\":{\"ada\":{\"4\":[\""
                + compact + "\",\"c\",\"" + clock.now() + "\"]}}}").getBytes(StandardCharsets.UTF_8));

        final VigilFiles files = files(idUser);
        assertEquals("cert", files.certificate());
        assertEquals(List.of("ch"), files.charters());
        assertEquals(Map.of("ada", 4L), files.held("g1"));
        assertEquals("kept", files.timeline("g1").get(0).body());
    }

    @Test
    public void anUnreadableFileCountsAsEmptyAndIsJournaled() throws IOException {
        final File dir = new File(root, "mesh-" + Integer.toHexString("ada".hashCode()) + "-ada");
        assertTrue(dir.mkdirs());
        Files.write(new File(dir, "state.json").toPath(), "{cut".getBytes(StandardCharsets.UTF_8));
        assertNull(files("ada").certificate());
        assertEquals(1, journal.find(Journal.Level.WARN, "unreadable state.json").size());
    }

    @Test
    public void theLogoutErasesTheVigilsOfEveryAccount() {
        files("ada").certificate("a");
        files("bob").certificate("b");
        assertEquals(2, root.listFiles().length);
        VigilFiles.eraseAll(root, Journal.SILENT);
        assertEquals(0, root.listFiles().length);
    }

    @Test
    public void theBytesOfAMediaGoWithTheirMessage() {
        final VigilFiles files = files("ada");
        final String media = VigilMedia.body(VigilMedia.IMAGE, "image/jpeg", new byte[]{9, 8, 7});
        files.message("g1", "ada", 1, message("g1", 1, VigilMedia.KIND, media, clock.now()), "c");
        files.media("g1", "ada", 1, new byte[]{9, 8, 7});
        files.message("g2", "ada", 1, message("g2", 1, VigilMedia.KIND, media, clock.now()), "c");
        files.media("g2", "ada", 1, new byte[]{1});
        assertArrayEquals(new byte[]{9, 8, 7}, files("ada").media("g1", "ada", 1));
        assertEquals("a media is in the timeline", VigilMedia.KIND, files.timeline("g1").get(0).kind());

        files.forget("g1");
        assertNull(files.media("g1", "ada", 1));
        assertArrayEquals("another group keeps its own", new byte[]{1}, files.media("g2", "ada", 1));

        // 31 days later the message is dropped, its bytes with it
        clock.advance(31 * DAY);
        final VigilFiles later = files("ada");
        assertTrue(later.timeline("g2").isEmpty());
        assertNull(later.media("g2", "ada", 1));
    }
}
