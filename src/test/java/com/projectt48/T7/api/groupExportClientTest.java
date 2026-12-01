package com.projectt48.T7.api;

import com.projectt48.T7.chat.GroupExportFormat;
import com.projectt48.T7.chat.GroupExportRequest;
import com.projectt48.T7.chat.GroupExportResult;
import com.projectt48.T7.host.Journal;
import com.projectt48.T7.internal.net.fakeServer;
import com.projectt48.T7.internal.net.wsConnection;
import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * The export of groups through a whole {@link clientT7}, its watches included (origin, version, maintenance). The first
 * tests plugged the scripted server straight into a transport and missed that the watches did not pass
 * {@code download} on: on a device, T8 beta122 got « this transport does not download files ».
 */
public class groupExportClientTest {

    private static final String BASE = "https://hif.example.com/";

    private final fakeServer server = new fakeServer();
    private final fakeServer.memory session = new fakeServer.memory("t1", "r1");
    private final clientT7 client = new clientT7(BASE, session, server, (wsConnection) (url, headers, listener) -> {
        throw new AssertionError("no stream expected");
    });

    private static byte[] zip() throws IOException {
        final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes, StandardCharsets.UTF_8)) {
            zip.putNextEntry(new ZipEntry("hif-export.json"));
            zip.write("{}".getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        }
        return bytes.toByteArray();
    }

    private GroupExportResult export() {
        return client.groups().export(new GroupExportRequest(List.of("g1"), true, false, GroupExportFormat.JSON),
                new ByteArrayOutputStream(), Journal.SILENT);
    }

    @Test
    public void theExportGoesThroughTheWatchesWithTheirHeaders() throws IOException {
        final byte[] zip = zip();
        server.answerDownload("exportGroups", fakeServer.download.file(zip));
        client.obsolete().clientVersion(138);
        client.origin().expect(BASE);
        final ByteArrayOutputStream file = new ByteArrayOutputStream();

        final GroupExportResult result = client.groups().export(
                new GroupExportRequest(List.of("g1"), true, false, GroupExportFormat.JSON), file, Journal.SILENT);

        assertTrue(result.outcome().name(), result.done());
        assertArrayEquals(zip, file.toByteArray());
        final fakeServer.request sent = server.requests.get(0);
        assertEquals("exportGroups", sent.route());
        assertEquals("t1", sent.token());
        assertEquals("138", sent.headers().get(obsolete.HEADER));
        assertEquals(origin.canonical(BASE), sent.headers().get(origin.HEADER));
    }

    @Test
    public void anotherServerIsNoticedByTheOriginWatch() {
        server.answerDownload("exportGroups", fakeServer.download.refusal(origin.HTTP_STATUS,
                "{\"error\":\"" + origin.REASON + "\",\"origin\":\"https://other.example.com\"}", null));
        client.origin().expect(BASE);

        assertEquals(GroupExportResult.Outcome.WRONG_SERVER, export().outcome());
        assertTrue(client.origin().refused());
        assertEquals("https://other.example.com", client.origin().answeredBy());
    }

    @Test
    public void aRefusedVersionIsNoticedByTheVersionWatch() {
        server.answerDownload("exportGroups", fakeServer.download.refusal(426, "{\"error\":\"obsolete\",\"minimum\":140}", null));
        client.obsolete().clientVersion(138);

        assertEquals(GroupExportResult.Outcome.UNAVAILABLE, export().outcome());
        assertTrue(client.obsolete().refused());
        assertEquals(140, client.obsolete().minimum());
    }

    @Test
    public void theMaintenanceStartsAndEndsWithTheExportsAnswers() throws IOException {
        server.answerDownload("exportGroups", fakeServer.download.refusal(503,
                "{\"error\":\"" + maintenance.ERROR + "\",\"retryAfter\":120}", "120"));
        server.answerDownload("exportGroups", fakeServer.download.file(zip()));

        assertEquals(GroupExportResult.Outcome.UNAVAILABLE, export().outcome());
        assertTrue(client.maintenance().active());
        assertEquals(120, client.maintenance().retryAfterSeconds());

        assertTrue(export().done());
        assertFalse(client.maintenance().active());
    }
}
