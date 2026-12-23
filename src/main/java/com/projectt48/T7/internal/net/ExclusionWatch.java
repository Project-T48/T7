package com.projectt48.T7.internal.net;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.jspecify.annotations.Nullable;

import java.io.OutputStream;
import java.util.Map;
import java.util.function.LongSupplier;

/**
 * The exclusion of the account from a HiF (HiF UNDERGROUND.md §6.1): {@code 403 {"error":"excluded","until":T}} on a
 * call, the closing {@code 4403 excluded:T} on the stream. It keeps the end HiF told, so that the host can say it.
 */
public final class ExclusionWatch {

    public static final String REASON = "excluded";
    public static final int CLOSE_CODE = 4403;
    private static final int HTTP_STATUS = 403;

    private final LongSupplier clock;
    private volatile long until;

    public ExclusionWatch() {
        this(System::currentTimeMillis);
    }

    ExclusionWatch(LongSupplier clock) {
        this.clock = clock;
    }

    /** When the exclusion ends, in milliseconds since the epoch; 0 when there is none, or once it is over. */
    public long until() {
        final long end = until;
        return end > clock.getAsLong() ? end : 0;
    }

    /** Wraps a transport: a refusal is noticed. */
    public httpCall watch(httpCall network) {
        return new httpCall() {
            @Override
            public httpResponse post(String url, Map<String, String> headers, Map<String, String> form) {
                return seen(url, network.post(url, headers, form));
            }

            @Override
            public httpResponse request(String method, String url, Map<String, String> headers, @Nullable String jsonBody) {
                return seen(url, network.request(method, url, headers, jsonBody));
            }

            @Override
            public downloadResponse download(String url, Map<String, String> headers, Map<String, String> form,
                                             OutputStream sink) {
                final downloadResponse response = network.download(url, headers, form, sink);
                note(refused(response.code(), response.body()));
                return response;
            }
        };
    }

    private httpCall.httpResponse seen(String url, httpCall.httpResponse response) {
        if (response == null) return null;
        // an account entered: what HiF said was about the one before it on this device
        if (response.successful() && (url.endsWith("/selectUserProfile") || url.endsWith("/selectUser"))) until = 0;
        note(refused(response.code(), response.body()));
        return response;
    }

    public void streamClosed(int code, @Nullable String reason) {
        note(closed(code, reason));
    }

    private void note(long end) {
        if (end >= 0) until = end;
    }

    /** The end told by a refused call (0 when it does not say), -1 when the answer is another one. */
    public static long refused(int code, @Nullable String body) {
        if (code != HTTP_STATUS || body == null || body.isBlank()) return -1;
        try {
            final JsonObject object = JsonParser.parseString(body).getAsJsonObject();
            if (!object.has("error") || !REASON.equals(object.get("error").getAsString())) return -1;
            return object.has("until") ? Math.max(0, object.get("until").getAsLong()) : 0;
        } catch (RuntimeException notJson) {
            return -1;
        }
    }

    /** The end told by a stream HiF closed for the exclusion (0 when it does not say), -1 for any other closing. */
    public static long closed(int code, @Nullable String reason) {
        if (code != CLOSE_CODE || reason == null || !reason.startsWith(REASON)) return -1;
        try {
            return Math.max(0, Long.parseLong(reason.substring(reason.indexOf(':') + 1)));
        } catch (NumberFormatException noEnd) {
            return 0;
        }
    }
}
