package com.projectt48.T7.internal.net;

import com.projectt48.T7.host.Journal;
import com.projectt48.T7.net.Network;
import com.projectt48.T7.testkit.RecordingJournal;
import mockwebserver3.MockResponse;
import mockwebserver3.MockWebServer;
import mockwebserver3.RecordedRequest;
import okhttp3.Response;
import okhttp3.WebSocket;
import okhttp3.WebSocketListener;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.Locale;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

/**
 * The engine of T7's network against OkHttp's test server: the real transport, the real WebSocket (HiF
 * T8-VERS-T7.md, phase 1). Plain HTTP here: the engine does not look at the scheme, T7's facades require HTTPS.
 */
public class OkHttpNetworkTest {

    private final RecordingJournal journal = new RecordingJournal();
    private MockWebServer server;
    private OkHttpNetwork network;

    @Before
    public void start() throws IOException {
        server = new MockWebServer();
        server.start();
        network = OkHttpNetwork.withLightPing(journal, 300);
    }

    @After
    public void stop() {
        server.close();
    }

    private String url(String path) {
        return server.url(path).toString();
    }

    // ------------------------------------------------------------------ calls

    @Test
    public void aFormPostCarriesItsFieldsAndHeadersAndReadsTheAnswer() throws Exception {
        server.enqueue(new MockResponse.Builder().code(200).body("answer").build());
        final httpCall.httpResponse response = network.calls().post(url("/getGroups"), Map.of("token", "t1"),
                Map.of("idGroup", "x y"));
        assertEquals(200, response.code());
        assertEquals("answer", response.body());
        final RecordedRequest request = server.takeRequest();
        assertEquals("POST", request.getMethod());
        assertEquals("t1", request.getHeaders().get("token"));
        assertEquals("idGroup=x+y", request.getBody().utf8());
    }

    @Test
    public void aJsonRequestCarriesItsBodyAndAsksForProblems() throws Exception {
        server.enqueue(new MockResponse.Builder().code(200).body("{}").build());
        server.enqueue(new MockResponse.Builder().code(204).build());
        network.calls().request("POST", url("/t10/login"), Map.of("Authorization", "Bearer a"), "{\"k\":1}");
        final httpCall.httpResponse empty = network.calls().request("GET", url("/t10/session"), Map.of(), null);
        final RecordedRequest post = server.takeRequest();
        assertEquals("{\"k\":1}", post.getBody().utf8());
        assertTrue(post.getHeaders().get("Content-Type").startsWith("application/json"));
        assertTrue(post.getHeaders().get("Accept").contains("application/problem+json"));
        assertEquals("Bearer a", post.getHeaders().get("Authorization"));
        assertEquals("GET", server.takeRequest().getMethod());
        assertEquals(204, empty.code());
        assertEquals("", empty.body());
    }

    @Test
    public void aRefusalGivesItsCodeItsBodyAndItsRetryAfter() {
        server.enqueue(new MockResponse.Builder().code(503).setHeader("Retry-After", "120")
                .body("{\"error\":\"maintenance\"}").build());
        final httpCall.httpResponse response = network.calls().post(url("/x"), Map.of(), Map.of());
        assertEquals(503, response.code());
        assertEquals("{\"error\":\"maintenance\"}", response.body());
        assertEquals("120", response.retryAfter());
        assertFalse(response.networkDown());
    }

    @Test
    public void aClosedServerIsANetworkErrorWrittenToTheJournal() {
        final String gone = url("/x");
        server.close();
        final httpCall.httpResponse response = network.calls().post(gone, Map.of("token", "secret"), Map.of("a", "b"));
        assertTrue(response.networkDown());
        assertNull(response.body());
        final List<RecordingJournal.Line> lines = journal.find(Journal.Level.WARN, "POST");
        assertEquals(1, lines.size());
        assertEquals(OkHttpNetwork.TAG, lines.get(0).tag());
        assertFalse("never a header in the journal", lines.get(0).message().contains("secret"));
    }

    @Test
    public void anAddressOkHttpRefusesIsANetworkError() {
        assertTrue(network.calls().post("not an address?token=secret", Map.of(), Map.of()).networkDown());
        assertFalse(journal.lines().get(0).message().contains("secret"));
    }

    // ------------------------------------------------------------------ uploads

    @Test
    public void anUploadSendsTheFieldsThenTheFileAndTellsItsProgress() throws Exception {
        final File file = Files.createTempFile("t7", ".jpg").toFile();
        file.deleteOnExit();
        Files.write(file.toPath(), new byte[100_000]);
        server.enqueue(new MockResponse.Builder().code(200).body("{\"path\":\"user/1/a/photo.jpg\",\"size\":100000}").build());
        final AtomicLong sent = new AtomicLong();
        final AtomicLong total = new AtomicLong();
        final httpCall.httpResponse response = network.calls().upload(url("/insertFileUser"), Map.of("token", "t1"),
                Map.of("dir", "a"), new httpCall.filePart("file", "photo.jpg", file, "image/jpeg"), (bytes, all) -> {
                    sent.set(bytes);
                    total.set(all);
                }).await();
        assertEquals(200, response.code());
        assertTrue(response.body().contains("photo.jpg"));
        assertTrue(total.get() > 100_000);
        assertEquals(total.get(), sent.get());
        final RecordedRequest request = server.takeRequest();
        final String body = request.getBody().string(java.nio.charset.StandardCharsets.ISO_8859_1);
        assertTrue(body.indexOf("name=\"dir\"") < body.indexOf("name=\"file\"; filename=\"photo.jpg\""));
        assertTrue(body.contains("Content-Type: image/jpeg"));
        assertEquals("t1", request.getHeaders().get("token"));
    }

    @Test
    public void aCancelledUploadIsANetworkError() throws Exception {
        final File file = Files.createTempFile("t7", ".bin").toFile();
        file.deleteOnExit();
        Files.write(file.toPath(), new byte[1000]);
        server.enqueue(new MockResponse.Builder().code(200).headersDelay(5, TimeUnit.SECONDS).body("{}").build());
        final httpCall.pendingUpload pending = network.calls().upload(url("/insertFileUser"), Map.of(), Map.of("dir", "a"),
                new httpCall.filePart("file", "f.bin", file, "application/octet-stream"), null);
        new Thread(() -> {
            try {
                Thread.sleep(300);
            } catch (InterruptedException ignored) {
            }
            pending.cancel();
        }).start();
        final long before = System.nanoTime();
        assertTrue(pending.await().networkDown());
        assertTrue("cancelled long before the answer", System.nanoTime() - before < TimeUnit.SECONDS.toNanos(4));
        assertEquals(1, journal.find(Journal.Level.INFO, "cancelled").size());
    }

    // ------------------------------------------------------------------ streams

    /** What a stream told T7, in order. */
    private static final class Heard implements wsConnection.listener {
        final BlockingQueue<String> events = new LinkedBlockingQueue<>();
        final List<Throwable> errors = new CopyOnWriteArrayList<>();

        @Override
        public void onOpen() {
            events.add("open");
        }

        @Override
        public void onMessage(String encryptedMessage) {
            events.add("message " + encryptedMessage);
        }

        @Override
        public void onClose(int code, String reason) {
            events.add("close " + code);
        }

        @Override
        public void onError(Throwable cause) {
            errors.add(cause);
            events.add("error");
        }

        String next() throws InterruptedException {
            final String event = events.poll(5, TimeUnit.SECONDS);
            assertNotNull("nothing heard", event);
            return event;
        }
    }

    /** A server side that says hello, echoes and confirms a closing. */
    private static final class Echo extends WebSocketListener {
        @Override
        public void onOpen(WebSocket webSocket, Response response) {
            webSocket.send("hello");
        }

        @Override
        public void onMessage(WebSocket webSocket, String text) {
            webSocket.send("echo " + text);
        }

        @Override
        public void onClosing(WebSocket webSocket, int code, String reason) {
            webSocket.close(code, reason);
        }
    }

    @Test
    public void aStreamOpensSpeaksAndCloses() throws Exception {
        server.enqueue(new MockResponse.Builder().webSocketUpgrade(new Echo()).build());
        final Heard heard = new Heard();
        final wsConnection.session session = network.streams(Network.Liveness.ACTIVE)
                .open(url("/ws/u/d/1"), Map.of("token", "t1"), heard);
        assertEquals("open", heard.next());
        assertEquals("message hello", heard.next());
        assertTrue(session.send("abc"));
        assertEquals("message echo abc", heard.next());
        session.close(1000, "bye");
        assertFalse(session.isOpen());
        assertFalse(session.send("late"));
        assertEquals("close 1000", heard.next());
        assertEquals("t1", server.takeRequest().getHeaders().get("token"));
    }

    @Test
    public void aRefusedHandshakeGivesItsStatus() throws Exception {
        server.enqueue(new MockResponse.Builder().code(401).body("session").build());
        final Heard heard = new Heard();
        network.streams(Network.Liveness.ACTIVE).open(url("/ws/u/d/1"), Map.of(), heard);
        assertEquals("error", heard.next());
        assertTrue(heard.errors.get(0) instanceof wsConnection.refused);
        assertEquals(401, ((wsConnection.refused) heard.errors.get(0)).status());
    }

    /** A WebSocket server that opens, reads the pings and never answers them: a line dead on the way back. */
    private static final class Mute implements AutoCloseable {
        private final ServerSocket socket = new ServerSocket(0, 1, InetAddress.getLoopbackAddress());

        Mute() throws IOException {
            final Thread serving = new Thread(this::serve, "mute");
            serving.setDaemon(true);
            serving.start();
        }

        String url() {
            return "http://127.0.0.1:" + socket.getLocalPort() + "/ws/u/d/1";
        }

        private void serve() {
            try (Socket client = socket.accept()) {
                final InputStream in = client.getInputStream();
                final StringBuilder head = new StringBuilder();
                while (!head.toString().endsWith("\r\n\r\n")) {
                    final int read = in.read();
                    if (read < 0) return;
                    head.append((char) read);
                }
                String key = "";
                for (String line : head.toString().split("\r\n")) {
                    if (line.toLowerCase(Locale.ROOT).startsWith("sec-websocket-key:")) key = line.substring(18).trim();
                }
                final String accept = Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-1")
                        .digest((key + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").getBytes(StandardCharsets.ISO_8859_1)));
                final OutputStream out = client.getOutputStream();
                out.write(("HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n"
                        + "Sec-WebSocket-Accept: " + accept + "\r\n\r\n").getBytes(StandardCharsets.ISO_8859_1));
                out.flush();
                final byte[] ignored = new byte[1024];
                while (in.read(ignored) >= 0) {
                    // the pings arrive here, and nothing goes back
                }
            } catch (Exception closed) {
                // the test is over
            }
        }

        @Override
        public void close() throws IOException {
            socket.close();
        }
    }

    @Test
    public void aLightStreamWithoutPongIsCut() throws Exception {
        try (Mute mute = new Mute()) {
            final Heard heard = new Heard();
            network.streams(Network.Liveness.LIGHT).open(mute.url(), Map.of(), heard);
            assertEquals("open", heard.next());
            assertEquals("error", heard.next());
            assertTrue(heard.errors.get(0) instanceof SocketTimeoutException);
            assertEquals(1, journal.find(Journal.Level.INFO, "pong").size());
        }
    }

    @Test
    public void aLightStreamWhoseServerAnswersStaysOpen() throws Exception {
        server.enqueue(new MockResponse.Builder().webSocketUpgrade(new WebSocketListener() {
        }).build());
        final Heard heard = new Heard();
        final wsConnection.session session = network.streams(Network.Liveness.LIGHT)
                .open(url("/ws/u/d/1"), Map.of(), heard);
        assertEquals("open", heard.next());
        // four light pings answered
        Thread.sleep(1_300);
        assertTrue(heard.errors.isEmpty());
        assertTrue(session.isOpen());
        session.close(1000, "bye");
    }

    // ------------------------------------------------------------------ one network

    @Test
    public void theLentClientSharesThePoolOfEveryCall() {
        assertSame(network.pool(), network.client().connectionPool());
        assertEquals(OkHttpNetwork.LENT_READ_SECONDS * 1000, network.client().readTimeoutMillis());
        assertEquals(OkHttpNetwork.LENT_CONNECT_SECONDS * 1000, network.client().connectTimeoutMillis());
    }

    @Test
    public void onlyANetworkOfT7IsAccepted() {
        final Network foreign = () -> null;
        assertThrows(IllegalArgumentException.class, () -> OkHttpNetwork.of(foreign));
        assertSame(network, OkHttpNetwork.of(network));
    }

    // ------------------------------------------------------------------ downloads (HiF exportGroups)

    @Test
    public void aDownloadCopiesTheBodyIntoTheSinkAndSendsItsForm() throws Exception {
        final byte[] file = new byte[200_000];
        for (int i = 0; i < file.length; i++) file[i] = (byte) i;
        server.enqueue(new MockResponse.Builder().code(200).body(new okio.Buffer().write(file)).build());
        final java.io.ByteArrayOutputStream sink = new java.io.ByteArrayOutputStream();

        final httpCall.downloadResponse response = network.calls().download(url("/exportGroups"), Map.of("token", "t1"),
                Map.of("format", "JSON"), sink);

        assertTrue(response.successful());
        assertEquals(file.length, response.bytes());
        org.junit.Assert.assertArrayEquals(file, sink.toByteArray());
        final RecordedRequest request = server.takeRequest();
        assertEquals("t1", request.getHeaders().get("token"));
        assertEquals("format=JSON", request.getBody().utf8());
    }

    @Test
    public void aRefusedDownloadGivesItsReasonAndWritesNothing() {
        server.enqueue(new MockResponse.Builder().code(429).setHeader("Retry-After", "600").body("busy").build());
        final java.io.ByteArrayOutputStream sink = new java.io.ByteArrayOutputStream();

        final httpCall.downloadResponse response = network.calls().download(url("/exportGroups"), Map.of(), Map.of(), sink);

        assertEquals(429, response.code());
        assertEquals("busy", response.body());
        assertEquals("600", response.retryAfter());
        assertEquals(0, sink.size());
        assertFalse(response.successful());
    }

    @Test
    public void aSinkThatRefusesIsToldApartFromTheNetwork() {
        server.enqueue(new MockResponse.Builder().code(200).body("zip bytes").build());
        final java.io.OutputStream full = new java.io.OutputStream() {
            @Override
            public void write(int b) throws IOException {
                throw new IOException("no space left");
            }
        };

        final httpCall.downloadResponse response = network.calls().download(url("/exportGroups"), Map.of(), Map.of(), full);

        assertEquals(httpCall.downloadFailure.SINK, response.failure());
        assertEquals(1, journal.find(Journal.Level.WARN, "the host's sink refused the bytes").size());
    }

    @Test
    public void aDownloadFromAClosedServerIsANetworkError() {
        final String gone = url("/exportGroups");
        server.close();

        final httpCall.downloadResponse response = network.calls().download(gone, Map.of("token", "secret"), Map.of(),
                new java.io.ByteArrayOutputStream());

        assertEquals(0, response.code());
        assertEquals(httpCall.downloadFailure.NETWORK, response.failure());
        assertFalse(journal.lines().get(0).message().contains("secret"));
    }
}
