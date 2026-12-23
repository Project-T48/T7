package com.projectt48.T7.internal.net;

import com.projectt48.T7.host.Journal;
import com.projectt48.T7.internal.host.Journals;
import com.projectt48.T7.net.Network;
import com.projectt48.T7.net.Transfer;
import okhttp3.Call;
import okhttp3.FormBody;
import okhttp3.MediaType;
import okhttp3.MultipartBody;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.WebSocket;
import okhttp3.WebSocketListener;
import okio.Buffer;
import okio.BufferedSink;
import okio.ForwardingSink;
import okio.Okio;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * The engine of T7's network, behind {@link Network#create}: the one class that knows OkHttp (owner's decision M5),
 * apart from the client lent by {@link Network#client()} (M6). One client holds the pool of connections and the
 * dispatcher; the calls, the uploads, the streams and the lent client are derived from it with their own delays,
 * and keep that pool.
 */
public final class OkHttpNetwork implements Network {

    /** Tag of the network's failures in the journal (HiF JOURNAL-CONNEXION.md, B), as T8 wrote them before. */
    static final String TAG = "T7-http";
    /** Tag of the stream's failures. */
    static final String TAG_STREAM = "T7-stream";

    static final long CONNECT_SECONDS = 20;
    static final long WRITE_SECONDS = 20;
    /** A call may wait two minutes for its answer: some of HiF's answers are long to build. */
    static final long CALL_READ_SECONDS = 120;
    /** A video may take five minutes to be stored and answered. */
    static final long UPLOAD_READ_SECONDS = 300;
    /** The lent client's delays: the ones the map had in T8. */
    static final long LENT_CONNECT_SECONDS = 15;
    static final long LENT_READ_SECONDS = 30;
    /** The ping of the Sanctuary's stream: a dead line is seen within 80 s. */
    static final long PING_SECONDS = 40;
    /**
     * The ping of a Shrine's stream: a dead line is seen within 150 s, for one waking of the radio every 75 s. OkHttp
     * shows no ping of HiF to T7 (its {@code okhttp3.internal.ws} is not exported to T7's module, and its read delay
     * does not apply to a WebSocket), so the stream cannot follow HiF's beat as T8 did: it pings, slowly.
     */
    static final long LIGHT_PING_MS = 75_000;
    /** The most of an upload's answer that is read (a path and a size). */
    static final long MAX_UPLOAD_ANSWER = 64 * 1024;

    private static final MediaType JSON = MediaType.get("application/json; charset=utf-8");
    /** The type of a file whose given type cannot be read. */
    private static final MediaType OCTET_STREAM = MediaType.get("application/octet-stream");
    private static final String ACCEPT_JSON = "application/json, application/problem+json";

    private final Journal journal;
    private final OkHttpClient calls;
    private final OkHttpClient uploads;
    private final OkHttpClient lent;
    private final httpCall http = new Http();
    private final wsConnection pinging;
    private final wsConnection following;

    private OkHttpNetwork(OkHttpClient.Builder base, Journal journal, long lightPingMs) {
        this.journal = journal;
        this.calls = base
                .connectTimeout(CONNECT_SECONDS, TimeUnit.SECONDS)
                .writeTimeout(WRITE_SECONDS, TimeUnit.SECONDS)
                .readTimeout(CALL_READ_SECONDS, TimeUnit.SECONDS)
                .build();
        this.uploads = calls.newBuilder().readTimeout(UPLOAD_READ_SECONDS, TimeUnit.SECONDS).build();
        this.lent = calls.newBuilder()
                .connectTimeout(LENT_CONNECT_SECONDS, TimeUnit.SECONDS)
                .readTimeout(LENT_READ_SECONDS, TimeUnit.SECONDS)
                .build();
        // no read delay on a stream: silence is normal between two messages, the ping finds a dead line
        this.pinging = new Ws(calls.newBuilder()
                .readTimeout(0, TimeUnit.MILLISECONDS)
                .pingInterval(PING_SECONDS, TimeUnit.SECONDS)
                .build(), "ping");
        this.following = new Ws(calls.newBuilder()
                .readTimeout(0, TimeUnit.MILLISECONDS)
                .pingInterval(lightPingMs, TimeUnit.MILLISECONDS)
                .build(), "light");
    }

    /** The network of a process, behind {@link Network#create}. */
    public static Network create(Journal journal) {
        return new OkHttpNetwork(new OkHttpClient.Builder(), journal, LIGHT_PING_MS);
    }

    /** For the tests: a faster light ping. */
    static OkHttpNetwork withLightPing(Journal journal, long lightPingMs) {
        return new OkHttpNetwork(new OkHttpClient.Builder(), journal, lightPingMs);
    }

    /** The engine of a network given to T7: only {@link Network#create} makes one. */
    public static OkHttpNetwork of(Network network) {
        if (network instanceof OkHttpNetwork engine) return engine;
        throw new IllegalArgumentException("a Network made by Network.create is required");
    }

    @Override
    public OkHttpClient client() {
        return lent;
    }

    /** The calls, T10-rest requests and uploads. */
    public httpCall calls() {
        return http;
    }

    /** The streams kept alive as {@code liveness} says. */
    public wsConnection streams(Liveness liveness) {
        return liveness == Liveness.LIGHT ? following : pinging;
    }

    /** The pool shared by every client of this network, for the tests. */
    okhttp3.ConnectionPool pool() {
        return calls.connectionPool();
    }

    // ------------------------------------------------------------------ calls

    private final class Http implements httpCall {

        @Override
        public httpResponse post(String url, Map<String, String> headers, Map<String, String> form) {
            final FormBody.Builder body = new FormBody.Builder();
            for (Map.Entry<String, String> field : form.entrySet()) body.add(field.getKey(), field.getValue());
            final Request request;
            try {
                request = withHeaders(new Request.Builder().url(url), headers).post(body.build()).build();
            } catch (IllegalArgumentException refused) {
                return refusedRequest("POST", url, refused);
            }
            return execute(calls, request);
        }

        @Override
        public httpResponse request(String method, String url, Map<String, String> headers, @Nullable String jsonBody) {
            final RequestBody body;
            if (jsonBody != null) body = RequestBody.create(jsonBody, JSON);
            else if ("GET".equals(method)) body = null;
            else body = RequestBody.create(new byte[0]); // OkHttp refuses a POST without a body
            final Request request;
            try {
                request = withHeaders(new Request.Builder().url(url).header("Accept", ACCEPT_JSON), headers)
                        .method(method, body).build();
            } catch (IllegalArgumentException refused) {
                return refusedRequest(method, url, refused);
            }
            return execute(calls, request);
        }

        @Override
        public downloadResponse download(String url, Map<String, String> headers, Map<String, String> form,
                                         OutputStream sink) {
            final FormBody.Builder body = new FormBody.Builder();
            for (Map.Entry<String, String> field : form.entrySet()) body.add(field.getKey(), field.getValue());
            final Request request;
            try {
                request = withHeaders(new Request.Builder().url(url), headers).post(body.build()).build();
            } catch (IllegalArgumentException refused) {
                refusedRequest("POST", url, refused);
                return downloadResponse.networkError();
            }
            // the delays of an upload: the server builds the file as it sends it, and may pause between two parts
            try (Response response = uploads.newCall(request).execute()) {
                if (!response.isSuccessful()) {
                    return new downloadResponse(response.code(), 0, response.peekBody(MAX_UPLOAD_ANSWER).string(),
                            response.header("Retry-After"), downloadFailure.NONE);
                }
                return copy(request, response, sink);
            } catch (IOException | RuntimeException e) {
                failed(request, e);
                return downloadResponse.networkError();
            }
        }

        @Override
        public pendingUpload upload(String url, Map<String, String> headers, Map<String, String> fields, filePart file,
                                    Transfer.@Nullable Progress progress) {
            final MultipartBody.Builder parts = new MultipartBody.Builder().setType(MultipartBody.FORM);
            for (Map.Entry<String, String> field : fields.entrySet()) parts.addFormDataPart(field.getKey(), field.getValue());
            final Call call;
            try {
                final MediaType type = MediaType.parse(file.mediaType());
                parts.addFormDataPart(file.field(), file.fileName(),
                        RequestBody.create(file.file(), type != null ? type : OCTET_STREAM));
                final RequestBody body = progress == null ? parts.build() : new Counted(parts.build(), progress);
                call = uploads.newCall(withHeaders(new Request.Builder().url(url), headers).post(body).build());
            } catch (IllegalArgumentException refused) {
                final httpResponse none = refusedRequest("POST", url, refused);
                return new pendingUpload() {
                    @Override
                    public httpResponse await() {
                        return none;
                    }

                    @Override
                    public void cancel() {
                    }
                };
            }
            return new pendingUpload() {
                @Override
                public httpResponse await() {
                    try (Response response = call.execute()) {
                        final String answer = response.isSuccessful() ? response.peekBody(MAX_UPLOAD_ANSWER).string() : null;
                        return new httpResponse(response.code(), answer, response.header("Retry-After"));
                    } catch (IOException | RuntimeException e) {
                        if (call.isCanceled()) Journals.info(journal, TAG, "upload " + where(call.request()) + ": cancelled");
                        else failed(call.request(), e);
                        return httpResponse.networkError();
                    }
                }

                @Override
                public void cancel() {
                    call.cancel();
                }
            };
        }
    }

    /** Copies the body of a download into the host's sink, telling a cut network from a sink that refuses. */
    private httpCall.downloadResponse copy(Request request, Response response, OutputStream sink) {
        final byte[] buffer = new byte[64 * 1024];
        long copied = 0;
        try (InputStream in = response.body().byteStream()) {
            while (true) {
                final int read;
                try {
                    read = in.read(buffer);
                } catch (IOException cut) {
                    failed(request, cut);
                    return new httpCall.downloadResponse(response.code(), copied, null, null, httpCall.downloadFailure.NETWORK);
                }
                if (read < 0) break;
                try {
                    sink.write(buffer, 0, read);
                } catch (IOException | RuntimeException refused) {
                    Journals.warn(journal, TAG, "download " + where(request) + ": the host's sink refused the bytes after "
                            + copied + " bytes: " + transport.describe(refused), null);
                    return new httpCall.downloadResponse(response.code(), copied, null, null, httpCall.downloadFailure.SINK);
                }
                copied += read;
            }
        } catch (IOException closing) {
            // the body was read whole: a failure to close it changes nothing for the file
            Journals.info(journal, TAG, "download " + where(request) + ": closing the body failed, " + transport.describe(closing));
        }
        try {
            sink.flush();
        } catch (IOException | RuntimeException refused) {
            Journals.warn(journal, TAG, "download " + where(request) + ": the host's sink refused to flush: "
                    + transport.describe(refused), null);
            return new httpCall.downloadResponse(response.code(), copied, null, null, httpCall.downloadFailure.SINK);
        }
        return new httpCall.downloadResponse(response.code(), copied, null, null, httpCall.downloadFailure.NONE);
    }

    private static Request.Builder withHeaders(Request.Builder request, Map<String, String> headers) {
        for (Map.Entry<String, String> header : headers.entrySet()) request.addHeader(header.getKey(), header.getValue());
        return request;
    }

    private httpCall.httpResponse execute(OkHttpClient client, Request request) {
        try (Response response = client.newCall(request).execute()) {
            // the body is read inside the try: outside it, the connection is already back in the pool
            return new httpCall.httpResponse(response.code(), response.body().string(), response.header("Retry-After"),
                    response.header(ContentsWatch.HEADER));
        } catch (IOException | RuntimeException e) {
            // a cut network is an ordinary case: T7 gets an answer, the journal gets the exception
            failed(request, e);
            return httpCall.httpResponse.networkError();
        }
    }

    /** An address or a method that OkHttp refuses: no answer, like a cut network. */
    private httpCall.httpResponse refusedRequest(String method, String url, IllegalArgumentException refused) {
        Journals.warn(journal, TAG, method + " " + cut(url) + ": " + transport.describe(refused), null);
        return httpCall.httpResponse.networkError();
    }

    /** The failure in the journal: the call and the exception with its causes, never a header nor a body. */
    private void failed(Request request, Throwable error) {
        Journals.warn(journal, TAG, request.method() + " " + where(request) + ": " + transport.describe(error), null);
    }

    private static String where(Request request) {
        return request.url().host() + request.url().encodedPath();
    }

    /** An address in the journal without its query, which could carry what is not to be written. */
    private static String cut(String url) {
        final int query = url.indexOf('?');
        return query < 0 ? url : url.substring(0, query);
    }

    /** A request body that tells how much of it was written. */
    private static final class Counted extends RequestBody {
        private final RequestBody body;
        private final Transfer.Progress progress;

        Counted(RequestBody body, Transfer.Progress progress) {
            this.body = body;
            this.progress = progress;
        }

        @Override
        public @Nullable MediaType contentType() {
            return body.contentType();
        }

        @Override
        public long contentLength() throws IOException {
            return body.contentLength();
        }

        @Override
        public void writeTo(BufferedSink sink) throws IOException {
            final long total = contentLength();
            final BufferedSink counting = Okio.buffer(new ForwardingSink(sink) {
                private long written;

                @Override
                public void write(Buffer source, long byteCount) throws IOException {
                    super.write(source, byteCount);
                    written += byteCount;
                    try {
                        progress.sent(written, total);
                    } catch (RuntimeException ignored) {
                        // the display of the progress never stops the sending
                    }
                }
            });
            body.writeTo(counting);
            counting.flush();
        }
    }

    // ------------------------------------------------------------------ streams

    private final class Ws implements wsConnection {
        private final OkHttpClient client;
        private final String kind;

        Ws(OkHttpClient client, String kind) {
            this.client = client;
            this.kind = kind;
        }

        @Override
        public session open(String url, Map<String, String> headers, listener listener) {
            final Request request = withHeaders(new Request.Builder().url(url), headers).build();
            final AtomicBoolean open = new AtomicBoolean(true);
            final String where = where(request);
            final WebSocket socket = client.newWebSocket(request, new WebSocketListener() {
                @Override
                public void onOpen(WebSocket webSocket, Response response) {
                    listener.onOpen();
                }

                @Override
                public void onMessage(WebSocket webSocket, String text) {
                    listener.onMessage(text);
                }

                @Override
                public void onClosing(WebSocket webSocket, int code, String reason) {
                    // the server asks for the closing: confirming it, or the connection stays half open until the
                    // network's delay
                    open.set(false);
                    webSocket.close(code, reason);
                }

                @Override
                public void onClosed(WebSocket webSocket, int code, String reason) {
                    open.set(false);
                    listener.onClose(code, reason);
                }

                @Override
                public void onFailure(WebSocket webSocket, Throwable cause, @Nullable Response response) {
                    open.set(false);
                    // the server answered the handshake with a status instead of opening (401: session unknown after
                    // a restart): T7 must know it to reopen the session before the next attempt
                    if (response != null && response.code() != 101) {
                        Journals.info(journal, TAG_STREAM, kind + " " + where + ": handshake refused, HTTP " + response.code());
                        listener.onError(new wsConnection.refused(response.code()));
                        return;
                    }
                    // a missing pong is a SocketTimeoutException « sent ping but didn't receive pong… »
                    Journals.info(journal, TAG_STREAM, kind + " " + where + ": " + transport.describe(cause));
                    listener.onError(cause);
                }
            });
            return new session() {
                @Override
                public boolean send(String message) {
                    return open.get() && socket.send(message);
                }

                @Override
                public void close(int code, String reason) {
                    if (open.compareAndSet(true, false)) socket.close(code, reason);
                }

                @Override
                public boolean isOpen() {
                    return open.get();
                }
            };
        }
    }
}
