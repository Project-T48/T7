package com.projectt48.T7.internal.chat;

import com.projectt48.T7.chat.GroupExportFormat;
import com.projectt48.T7.chat.GroupExportRequest;
import com.projectt48.T7.chat.GroupExportResult;
import com.projectt48.T7.host.Journal;
import com.projectt48.T7.internal.net.fakeServer;
import com.projectt48.T7.internal.net.httpCall;
import com.projectt48.T7.internal.net.transport;
import com.projectt48.T7.testkit.RecordingJournal;
import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** The export of groups seen from T7 (HiF EXPORT.md): what it sends, what each answer means, what it journalises. */
public class GroupExportRunTest {

    private final RecordingJournal journal = new RecordingJournal();

    /** A zip like HiF's: one group file, then the summary. */
    private static byte[] zip() throws IOException {
        final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes, StandardCharsets.UTF_8)) {
            zip.putNextEntry(new ZipEntry("g1.json"));
            zip.write("{\"exportImport\":{}}".getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
            zip.putNextEntry(new ZipEntry("hif-export.json"));
            zip.write("{\"exportImport\":{}}".getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        }
        return bytes.toByteArray();
    }

    private static GroupExportRequest named(String... ids) {
        return new GroupExportRequest(List.of(ids), true, false, GroupExportFormat.YAML);
    }

    // ------------------------------------------------------------------ what is sent

    @Test
    public void everyGroupLeavesTheListOutAndNamedGroupsAreJoined() {
        final Map<String, String> all = GroupExportRun.parameters(GroupExportRequest.everyGroup(false, true, GroupExportFormat.XML));
        assertFalse(all.containsKey("idGroups"));
        assertEquals("false", all.get("includeNoUserContent"));
        assertEquals("true", all.get("include13CircleContent"));
        assertEquals("XML", all.get("format"));

        assertEquals("g1,g2", GroupExportRun.parameters(named("g1", " g2 ", "g1", "")).get("idGroups"));
    }

    @Test
    public void theRequestDropsBlanksAndDuplicatesAndDefaultsToJson() {
        final GroupExportRequest request = new GroupExportRequest(Arrays.asList("a", null, " ", "a", "b"), false, false, null);
        assertEquals(List.of("a", "b"), request.idGroups());
        assertEquals(GroupExportFormat.JSON, request.format());
        assertTrue(new GroupExportRequest(null, false, false, GroupExportFormat.JSON).allGroups());
    }

    @Test
    public void tooManyGroupsAreRefusedBeforeSending() {
        final List<String> ids = new ArrayList<>();
        for (int i = 0; i <= GroupExportRequest.MAX_GROUPS; i++) ids.add("g" + i);
        final fakeServer server = new fakeServer();

        final GroupExportResult result = GroupExportRun.run(server.transport(new fakeServer.memory("t1", "r1")),
                new GroupExportRequest(ids, false, false, GroupExportFormat.JSON), new ByteArrayOutputStream(), journal);

        assertEquals(GroupExportResult.Outcome.REFUSED, result.outcome());
        assertTrue(server.requests.isEmpty());
        assertEquals(1, journal.find(Journal.Level.WARN, "refused before sending").size());
    }

    // ------------------------------------------------------------------ end to end on the transport

    @Test
    public void aWholeZipIsWrittenAndDone() throws IOException {
        final byte[] zip = zip();
        final fakeServer server = new fakeServer().answerDownload("exportGroups", fakeServer.download.file(zip));
        final ByteArrayOutputStream file = new ByteArrayOutputStream();

        final GroupExportResult result = GroupExportRun.run(server.transport(new fakeServer.memory("t1", "r1")),
                named("g1"), file, journal);

        assertTrue(result.done());
        assertEquals(zip.length, result.bytes());
        assertArrayEquals(zip, file.toByteArray());
        final fakeServer.request sent = server.requests.get(0);
        assertEquals("t1", sent.token());
        assertEquals("g1", sent.form().get("idGroups"));
        assertEquals("YAML", sent.form().get("format"));
        assertEquals(1, journal.find(Journal.Level.INFO, "export asked: 1 group(s), format YAML").size());
        assertEquals(1, journal.find(Journal.Level.INFO, "export done: " + zip.length + " bytes").size());
        assertEquals(GroupExportRun.TAG, journal.lines().get(0).tag());
    }

    @Test
    public void aZipCutByHiFIsIncomplete() throws IOException {
        final byte[] zip = zip();
        final byte[] cut = Arrays.copyOf(zip, zip.length - 30);
        final fakeServer server = new fakeServer().answerDownload("exportGroups", fakeServer.download.file(cut));

        final GroupExportResult result = GroupExportRun.run(server.transport(new fakeServer.memory("t1", "r1")),
                named("g1"), new ByteArrayOutputStream(), journal);

        assertEquals(GroupExportResult.Outcome.INCOMPLETE, result.outcome());
        assertEquals("server", result.reason());
        assertEquals(1, journal.find(Journal.Level.WARN, "export INCOMPLETE").size());
    }

    @Test
    public void aZipCutByTheNetworkIsIncomplete() throws IOException {
        final fakeServer server = new fakeServer().answerDownload("exportGroups", fakeServer.download.cut(zip(), 40));

        final GroupExportResult result = GroupExportRun.run(server.transport(new fakeServer.memory("t1", "r1")),
                named("g1"), new ByteArrayOutputStream(), journal);

        assertEquals(GroupExportResult.Outcome.INCOMPLETE, result.outcome());
        assertEquals("network", result.reason());
        assertEquals(40, result.bytes());
    }

    @Test
    public void aLostSessionIsRenewedOnceAndTheExportGoesOn() throws IOException {
        final byte[] zip = zip();
        final fakeServer server = new fakeServer()
                .answerDownload("exportGroups", fakeServer.download.refusal(401, "SESSION_EXPIRED", null))
                .answer("renewSession", fakeServer.renewed("t2", "r2"))
                .answerDownload("exportGroups", fakeServer.download.file(zip));
        final fakeServer.memory session = new fakeServer.memory("t1", "r1");

        final GroupExportResult result = GroupExportRun.run(server.transport(session), named("g1"),
                new ByteArrayOutputStream(), journal);

        assertTrue(result.done());
        assertEquals("t2", server.requests.get(2).token());
        assertEquals("t2", session.token);
    }

    @Test
    public void aSessionThatCannotBeRenewedIsSession() {
        final fakeServer server = new fakeServer()
                .answerDownload("exportGroups", fakeServer.download.refusal(401, "SESSION_EXPIRED", null))
                .answer("renewSession", fakeServer.refused(transport.REASON_RENEWAL_REFUSED));
        final List<String> incidents = new ArrayList<>();
        final transport wire = server.transport(new fakeServer.memory("t1", "r1"));
        wire.incidents((path, reason, detail) -> incidents.add(path + " " + reason));

        final GroupExportResult result = GroupExportRun.run(wire, named("g1"), new ByteArrayOutputStream(), journal);

        assertEquals(GroupExportResult.Outcome.SESSION, result.outcome());
        assertEquals(List.of("exportGroups session"), incidents);
    }

    @Test
    public void refusalsKeepHiFsWord() {
        final fakeServer server = new fakeServer()
                .answerDownload("exportGroups", fakeServer.download.refusal(429, "busy", "600"))
                .answerDownload("exportGroups", fakeServer.download.refusal(400, "var", null))
                .answerDownload("exportGroups", fakeServer.download.refusal(503, "sql", null))
                .answerDownload("exportGroups", fakeServer.download.refusal(421, "other", null))
                .answerDownload("exportGroups", fakeServer.download.noAnswer());
        final transport wire = server.transport(new fakeServer.memory("t1", "r1"));

        final GroupExportResult busy = GroupExportRun.run(wire, named("g1"), new ByteArrayOutputStream(), journal);
        assertEquals(GroupExportResult.Outcome.BUSY, busy.outcome());
        assertEquals(600, busy.retryAfterSeconds());
        assertEquals("busy", busy.reason());

        final GroupExportResult invalid = GroupExportRun.run(wire, named("g1"), new ByteArrayOutputStream(), journal);
        assertEquals(GroupExportResult.Outcome.REFUSED, invalid.outcome());
        assertEquals("var", invalid.reason());

        final GroupExportResult down = GroupExportRun.run(wire, named("g1"), new ByteArrayOutputStream(), journal);
        assertEquals(GroupExportResult.Outcome.UNAVAILABLE, down.outcome());
        assertEquals("sql", down.reason());

        assertEquals(GroupExportResult.Outcome.WRONG_SERVER,
                GroupExportRun.run(wire, named("g1"), new ByteArrayOutputStream(), journal).outcome());
        assertEquals(GroupExportResult.Outcome.NETWORK,
                GroupExportRun.run(wire, named("g1"), new ByteArrayOutputStream(), journal).outcome());
        assertEquals("every failure is journalised", 5, journal.find(Journal.Level.WARN, "export ").size());
    }

    @Test
    public void aFileThatRefusesTheBytesIsWriteFailed() throws IOException {
        final fakeServer server = new fakeServer().answerDownload("exportGroups", fakeServer.download.file(zip()));
        final OutputStream full = new OutputStream() {
            @Override
            public void write(int b) throws IOException {
                throw new IOException("no space left");
            }
        };

        final GroupExportResult result = GroupExportRun.run(server.transport(new fakeServer.memory("t1", "r1")),
                named("g1"), full, journal);

        assertEquals(GroupExportResult.Outcome.WRITE_FAILED, result.outcome());
    }

    // ------------------------------------------------------------------ pure parts

    @Test
    public void theRetryDelayIsBounded() {
        assertEquals(60, GroupExportRun.retryAfter(null));
        assertEquals(60, GroupExportRun.retryAfter("Wed, 21 Oct 2026 07:28:00 GMT"));
        assertEquals(1, GroupExportRun.retryAfter("0"));
        assertEquals(3600, GroupExportRun.retryAfter("99999"));
        assertEquals(600, GroupExportRun.retryAfter(" 600 "));
    }

    @Test
    public void aSuccessWithoutTheEndOfAZipIsIncomplete() {
        final httpCall.downloadResponse ok = new httpCall.downloadResponse(200, 10, null, null, httpCall.downloadFailure.NONE);
        assertEquals(GroupExportResult.Outcome.DONE, GroupExportRun.classify(ok, true).outcome());
        assertEquals(GroupExportResult.Outcome.INCOMPLETE, GroupExportRun.classify(ok, false).outcome());
        assertEquals(GroupExportResult.Outcome.UNAVAILABLE, GroupExportRun.classify(
                new httpCall.downloadResponse(500, 0, null, null, httpCall.downloadFailure.NONE), false).outcome());
        assertEquals("http-500", GroupExportRun.classify(
                new httpCall.downloadResponse(500, 0, null, null, httpCall.downloadFailure.NONE), false).reason());
    }

    @Test
    public void theTailSeesTheEndOfAZipWhateverTheWrites() throws IOException {
        final byte[] zip = zip();
        final GroupExportRun.ZipTail bytes = new GroupExportRun.ZipTail(new ByteArrayOutputStream());
        bytes.write(zip, 0, zip.length);
        assertTrue(bytes.whole());

        final GroupExportRun.ZipTail single = new GroupExportRun.ZipTail(new ByteArrayOutputStream());
        for (byte b : zip) single.write(b);
        assertTrue(single.whole());

        final GroupExportRun.ZipTail pieces = new GroupExportRun.ZipTail(new ByteArrayOutputStream());
        for (int i = 0; i < zip.length; i += 7) pieces.write(zip, i, Math.min(7, zip.length - i));
        assertTrue(pieces.whole());

        final GroupExportRun.ZipTail cut = new GroupExportRun.ZipTail(new ByteArrayOutputStream());
        cut.write(zip, 0, zip.length - 1);
        assertFalse(cut.whole());

        assertFalse(new GroupExportRun.ZipTail(new ByteArrayOutputStream()).whole());
    }
}
