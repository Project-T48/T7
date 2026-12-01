package com.projectt48.T7.api;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.projectt48.T7.internal.net.httpCall;
import org.jspecify.annotations.Nullable;

import java.io.OutputStream;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The minimum version of T8 (HiF APRES-TESTS.md §13, owner, 2026-11-16: it only goes up, and HiF refuses what is
 * older). The host gives the {@code versionCode} of its application ({@link #clientVersion(int)}), sent on every call
 * in the header {@link #HEADER}. HiF refuses a T8 too old with {@code 426 {"error":"obsolete","minimum":N}} on a call
 * and closes its stream with {@link #CLOSE_CODE} {@link #REASON}, at its opening as when the minimum is raised.
 *
 * <p>T7 tells the host once ({@link listener}); the host shows its update screen and stops reconnecting the stream
 * ({@link #refusedStream}: a closing that is final).
 */
public final class obsolete {

    /** The header in which the {@code versionCode} of T8 travels. */
    public static final String HEADER = "T8-Version";
    /** The code of a stream closed for a T8 too old. */
    public static final int CLOSE_CODE = 4426;
    /** The reason of that closing, and the error of a refused call. */
    public static final String REASON = "obsolete";
    /** The status of a refused call: « upgrade required ». */
    static final int HTTP_STATUS = 426;

    /** Told once, the first time HiF refuses this version. */
    public interface listener {
        /** @param minimum the minimum version HiF asks for; 0 when the stream closing did not say */
        void refused(int minimum);
    }

    private volatile int clientVersion;
    private volatile boolean refused;
    private volatile int minimum;
    private volatile @Nullable listener listener;

    obsolete() {
    }

    /** The {@code versionCode} of the host's application, sent on every call; 0 (the default) sends nothing. */
    public void clientVersion(int versionCode) {
        this.clientVersion = Math.max(0, versionCode);
    }

    public int clientVersion() {
        return clientVersion;
    }

    /** Did HiF refuse this version? */
    public boolean refused() {
        return refused;
    }

    /** The minimum HiF asked for; 0 when unknown. */
    public int minimum() {
        return minimum;
    }

    /** Plugs the listener; {@code null} unplugs. */
    public void listener(@Nullable listener listener) {
        this.listener = listener;
    }

    /** Is this closing of the stream a refusal of the version (final: no reconnection)? */
    public static boolean refusedStream(int code, @Nullable String reason) {
        return code == CLOSE_CODE && REASON.equals(reason);
    }

    /** Wraps a transport: the version goes with every call, and a refusal is noticed. */
    httpCall watch(httpCall network) {
        return new httpCall() {
            @Override
            public httpResponse post(String url, Map<String, String> headers, Map<String, String> form) {
                return seen(network.post(url, withVersion(headers), form));
            }

            @Override
            public httpResponse request(String method, String url, Map<String, String> headers,
                                        @Nullable String jsonBody) {
                return seen(network.request(method, url, withVersion(headers), jsonBody));
            }

            // the export of groups (HiF EXPORT.md): the same header and the same watch
            @Override
            public downloadResponse download(String url, Map<String, String> headers, Map<String, String> form,
                                             OutputStream sink) {
                final downloadResponse response = network.download(url, withVersion(headers), form, sink);
                if (response.code() != 0) seen(new httpResponse(response.code(), response.body(), response.retryAfter()));
                return response;
            }
        };
    }

    Map<String, String> withVersion(@Nullable Map<String, String> headers) {
        final int version = clientVersion;
        if (version <= 0) return headers;
        final Map<String, String> copy = headers == null ? new LinkedHashMap<>() : new LinkedHashMap<>(headers);
        copy.put(HEADER, Integer.toString(version));
        return copy;
    }

    httpCall.httpResponse seen(httpCall.httpResponse response) {
        if (response != null && !response.networkDown() && response.code() == HTTP_STATUS) {
            final int asked = minimumOf(response.body());
            if (asked >= 0) refuse(asked);
        }
        return response;
    }

    void streamClosed(int code, @Nullable String reason) {
        if (refusedStream(code, reason)) refuse(0);
    }

    private void refuse(int asked) {
        final boolean first;
        synchronized (this) {
            first = !refused;
            refused = true;
            if (asked > 0) minimum = asked;
        }
        final listener current = listener;
        if (first && current != null) {
            try {
                current.refused(minimum);
            } catch (RuntimeException ignored) {
                // a host's listener must not break the call that brought the news
            }
        }
    }

    /** The {@code minimum} of a refusal body (0 when absent), or -1 when the body is not one. */
    static int minimumOf(@Nullable String body) {
        if (body == null || body.isBlank()) return -1;
        try {
            final JsonElement parsed = JsonParser.parseString(body);
            if (!parsed.isJsonObject()) return -1;
            final JsonObject object = parsed.getAsJsonObject();
            if (!object.has("error") || !REASON.equals(object.get("error").getAsString())) return -1;
            return object.has("minimum") ? Math.max(0, object.get("minimum").getAsInt()) : 0;
        } catch (RuntimeException notJson) {
            return -1;
        }
    }
}
