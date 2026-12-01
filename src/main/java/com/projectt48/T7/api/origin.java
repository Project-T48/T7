package com.projectt48.T7.api;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.projectt48.T7.internal.net.httpCall;
import org.jspecify.annotations.Nullable;

import java.io.OutputStream;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * The server a call is meant for (HiF APRES-TESTS.md §20, owner, 2026-11-17: the public address is the id of a
 * server). The host tells which address it means ({@link #expect(String)}); T7 sends it on every call and on the
 * opening of the stream, in the header {@link #HEADER}. A HiF whose own public address differs answers
 * {@code 421 {"error":"wrongServer","origin":"…"}} on a call and refuses the handshake of the stream with 421: nothing
 * meant for one instance lands on another (a name that moved, a DNS pointing elsewhere, a mix-up in the host).
 *
 * <p>T7 tells the host once ({@link listener}); a call refused this way fails with
 * {@link com.projectt48.T7.records.serverResponse#REASON_WRONG_SERVER}. Without an expected address (the default),
 * nothing is sent and HiF does not check.
 */
public final class origin {

    /** The header in which the public address of the server meant travels. */
    public static final String HEADER = "HiF-Origin";
    /** The error of a call that reached another server. */
    public static final String REASON = "wrongServer";
    /** The status of that refusal: « misdirected request ». */
    public static final int HTTP_STATUS = 421;

    /** Told once, the first time a server says it is not the one meant. */
    public interface listener {
        /** @param answeredBy the public address of the server that answered; empty when it did not say */
        void wrongServer(String answeredBy);
    }

    private volatile @Nullable String expected;
    private volatile boolean refused;
    private volatile String answeredBy = "";
    private volatile @Nullable listener listener;

    origin() {
    }

    /** The public address of the server meant, sent on every call; {@code null} or blank sends nothing. */
    public void expect(@Nullable String address) {
        this.expected = address == null || address.isBlank() ? null : canonical(address);
    }

    /** The address sent, written the canonical way; {@code null} when none. */
    public @Nullable String expected() {
        return expected;
    }

    /** Did a server say it is not the one meant? */
    public boolean refused() {
        return refused;
    }

    /** The address of the server that refused, as it said it; empty when unknown. */
    public String answeredBy() {
        return answeredBy;
    }

    /** Plugs the listener; {@code null} unplugs. */
    public void listener(@Nullable listener listener) {
        this.listener = listener;
    }

    /**
     * One way of writing an address: case, final slashes and the default port of HTTPS do not count. The same rule as
     * HiF's {@code OriginFilter}, so that the host can use it as the id of a server.
     */
    public static String canonical(String address) {
        String text = address.strip().toLowerCase(Locale.ROOT);
        while (text.endsWith("/")) text = text.substring(0, text.length() - 1);
        if (text.startsWith("https://") && text.endsWith(":443")) text = text.substring(0, text.length() - 4);
        return text;
    }

    /** Are these two ways of writing one address? */
    public static boolean same(@Nullable String a, @Nullable String b) {
        return a != null && b != null && canonical(a).equals(canonical(b));
    }

    /** Wraps a transport: the address goes with every call, and a refusal is noticed. */
    httpCall watch(httpCall network) {
        return new httpCall() {
            @Override
            public httpResponse post(String url, Map<String, String> headers, Map<String, String> form) {
                return seen(network.post(url, withOrigin(headers), form));
            }

            @Override
            public httpResponse request(String method, String url, Map<String, String> headers,
                                        @Nullable String jsonBody) {
                return seen(network.request(method, url, withOrigin(headers), jsonBody));
            }

            // the export of groups (HiF EXPORT.md): the same header and the same watch, or the route would never be
            // reached through a client (T8 beta122 on a device: « this transport does not download files »)
            @Override
            public downloadResponse download(String url, Map<String, String> headers, Map<String, String> form,
                                             OutputStream sink) {
                final downloadResponse response = network.download(url, withOrigin(headers), form, sink);
                if (response.code() != 0) seen(new httpResponse(response.code(), response.body(), response.retryAfter()));
                return response;
            }
        };
    }

    Map<String, String> withOrigin(@Nullable Map<String, String> headers) {
        final String address = expected;
        if (address == null) return headers;
        final Map<String, String> copy = headers == null ? new LinkedHashMap<>() : new LinkedHashMap<>(headers);
        copy.put(HEADER, address);
        return copy;
    }

    httpCall.httpResponse seen(httpCall.httpResponse response) {
        if (response != null && !response.networkDown() && response.code() == HTTP_STATUS) {
            final String said = answeredByOf(response.body());
            if (said != null) refuse(said);
        }
        return response;
    }

    /** The handshake of the stream was refused with {@link #HTTP_STATUS}. */
    void streamRefused() {
        if (expected != null) refuse("");
    }

    private void refuse(String said) {
        final boolean first;
        synchronized (this) {
            first = !refused;
            refused = true;
            if (!said.isEmpty()) answeredBy = said;
        }
        final listener current = listener;
        if (first && current != null) {
            try {
                current.wrongServer(answeredBy);
            } catch (RuntimeException ignored) {
                // a host's listener must not break the call that brought the news
            }
        }
    }

    /** The {@code origin} of a refusal body (empty when absent), or {@code null} when the body is not one. */
    static @Nullable String answeredByOf(@Nullable String body) {
        if (body == null || body.isBlank()) return null;
        try {
            final JsonElement parsed = JsonParser.parseString(body);
            if (!parsed.isJsonObject()) return null;
            final JsonObject object = parsed.getAsJsonObject();
            if (!object.has("error") || !REASON.equals(object.get("error").getAsString())) return null;
            return object.has("origin") && !object.get("origin").isJsonNull() ? object.get("origin").getAsString() : "";
        } catch (RuntimeException notJson) {
            return null;
        }
    }
}
