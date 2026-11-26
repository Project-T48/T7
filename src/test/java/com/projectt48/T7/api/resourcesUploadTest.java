package com.projectt48.T7.api;

import com.projectt48.T7.internal.net.fakeServer;
import com.projectt48.T7.internal.net.httpCall;
import com.projectt48.T7.internal.net.wsConnection;
import com.projectt48.T7.net.Transfer;
import com.projectt48.T7.records.uploadOutcome;
import com.projectt48.T7.records.uploadResult;
import org.jspecify.annotations.Nullable;
import org.junit.Test;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

/** The uploads of a {@code clientT7}: what they carry, and what is decided before sending (HiF T8-VERS-T7.md, phase 1). */
public class resourcesUploadTest {

    private static final String BASE = "https://hif.example.com/";
    private static final String STORED = resources.userFilePath("u1", "a", "photo.jpg");

    /** A network that records the upload it was given and answers it. */
    private static final class Wire implements httpCall {
        String url;
        Map<String, String> headers;
        Map<String, String> fields;
        filePart file;
        httpResponse answer = new httpResponse(200, "{\"path\":\"" + STORED + "\",\"size\":3}", null);
        boolean cancelled;

        @Override
        public httpResponse post(String url, Map<String, String> headers, Map<String, String> form) {
            throw new AssertionError("no call expected");
        }

        @Override
        public pendingUpload upload(String url, Map<String, String> headers, Map<String, String> fields, filePart file,
                                    Transfer.@Nullable Progress progress) {
            this.url = url;
            this.headers = headers;
            this.fields = fields;
            this.file = file;
            return new pendingUpload() {
                @Override
                public httpResponse await() {
                    return cancelled ? httpResponse.networkError() : answer;
                }

                @Override
                public void cancel() {
                    cancelled = true;
                }
            };
        }
    }

    private final Wire wire = new Wire();
    private final fakeServer.memory session = new fakeServer.memory(null, null);
    private final clientT7 client = new clientT7(BASE, session, wire, (wsConnection) (url, headers, listener) -> {
        throw new AssertionError("no stream expected");
    });

    private static File file() throws IOException {
        final File file = Files.createTempFile("t7", ".jpg").toFile();
        file.deleteOnExit();
        Files.write(file.toPath(), new byte[]{1, 2, 3});
        return file;
    }

    @Test
    public void anUploadCarriesTheTokenTheVersionAndTheTempleMeant() throws IOException {
        session.sessionToken("t1");
        client.obsolete().clientVersion(117);
        client.origin().expect("https://hif.example.com");
        final uploadResult result = client.resources().upload("a", "photo.jpg", file(), "image/jpeg", null).result();
        assertEquals(uploadOutcome.OK, result.outcome());
        assertEquals(STORED, result.path());
        assertEquals(BASE + "insertFileUser", wire.url);
        assertEquals("t1", wire.headers.get(resources.TOKEN_HEADER));
        assertEquals("117", wire.headers.get(obsolete.HEADER));
        assertEquals("https://hif.example.com", wire.headers.get(origin.HEADER));
        assertEquals("application/json", wire.headers.get("Accept"));
        assertEquals(Map.of("dir", "a"), wire.fields);
        assertEquals("file", wire.file.field());
        assertEquals("photo.jpg", wire.file.fileName());
        assertEquals("image/jpeg", wire.file.mediaType());
    }

    @Test
    public void theNameIsSanitisedAsTheServerStoresIt() throws IOException {
        session.sessionToken("t1");
        client.resources().upload("a", "ma photo.jpg", file(), "image/jpeg", null).result();
        assertEquals(resources.sanitizeFileName("ma photo.jpg"), wire.file.fileName());
        assertFalse(wire.headers.containsKey(origin.HEADER));
        assertFalse(wire.headers.containsKey(obsolete.HEADER));
    }

    @Test
    public void withoutASessionNothingLeaves() throws IOException {
        final uploadResult result = client.resources().upload("a", "photo.jpg", file(), "image/jpeg", null).result();
        assertEquals(uploadOutcome.LOGIN_AGAIN, result.outcome());
        assertNull(wire.url);
    }

    @Test
    public void aMissingFileOrAMissingFolderIsAFailureWithoutSending() throws IOException {
        session.sessionToken("t1");
        assertEquals(uploadOutcome.FAIL, client.resources()
                .upload("a", "photo.jpg", new File("does-not-exist.jpg"), "image/jpeg", null).result().outcome());
        assertEquals(uploadOutcome.FAIL, client.resources().upload(" ", "photo.jpg", file(), "image/jpeg", null)
                .result().outcome());
        assertNull(wire.url);
    }

    @Test
    public void theAnswerIsClassifiedByTheRuleOfTheContract() throws IOException {
        session.sessionToken("t1");
        wire.answer = new httpCall.httpResponse(429, null, "30");
        final uploadResult result = client.resources().upload("a", "photo.jpg", file(), "image/jpeg", null).result();
        assertEquals(uploadOutcome.RETRY_LATER, result.outcome());
        assertEquals(30, result.retryAfterSeconds());
    }

    @Test
    public void aCancelledTransferIsANetworkError() throws IOException {
        session.sessionToken("t1");
        final Transfer transfer = client.resources().upload("a", "photo.jpg", file(), "image/jpeg", null);
        transfer.cancel();
        assertTrue(wire.cancelled);
        assertEquals(uploadResult.networkError(), transfer.result());
    }

    @Test
    public void resourcesBuiltFromAnAddressAloneCannotSend() {
        assertThrows(IllegalStateException.class,
                () -> new resources(BASE).upload("a", "photo.jpg", file(), "image/jpeg", null));
    }
}
