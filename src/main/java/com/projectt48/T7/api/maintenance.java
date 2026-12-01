package com.projectt48.T7.api;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.projectt48.T7.internal.net.httpCall;
import org.jspecify.annotations.Nullable;

import java.io.OutputStream;
import java.util.Map;

/**
 * Whether the server is under maintenance: HiF in emergency mode (a database unreachable, or a maintenance asked by
 * its developers), or under a maintenance of its administration (HiF APRES-TESTS.md §13), answers every call with
 * {@code 503 {"error":"maintenance","retryAfter":N,"until":T}} and closes the stream with {@code 1013 maintenance}.
 * {@code until} is the end the administration told, in milliseconds since the epoch (0 or absent: none); past it, the
 * maintenance goes on until the administration reopens.
 *
 * <p>T7 sees it on every answer that goes through the client ({@link #watch}) and on the closing of the stream, and
 * tells the host once when it starts and once when it ends ({@link listener}): the host shows "server under
 * maintenance" and simply keeps calling — the first ordinary answer ends the maintenance. Nothing is retried here:
 * the host's own retries and the stream's reconnection policy do that, the {@code Retry-After} being only a hint.
 */
public final class maintenance {

    /** The reason with which HiF closes the stream while under maintenance. */
    public static final String REASON = "maintenance";

    /** The error code of the body HiF answers while under maintenance. */
    static final String ERROR = "maintenance";

    /** Told when the maintenance starts and when it ends. */
    public interface listener {
        /**
         * @param active            the server is under maintenance
         * @param retryAfterSeconds when it said to call again, in seconds; 0 when it ends or did not say
         */
        void changed(boolean active, long retryAfterSeconds);
    }

    private volatile boolean active;
    private volatile long retryAfterSeconds;
    private volatile long until;
    private volatile @Nullable listener listener;

    maintenance() {
    }

    /** Is the server under maintenance, as far as the last answer says? */
    public boolean active() {
        return active;
    }

    /** What the server said about calling again, in seconds; 0 when it is not under maintenance. */
    public long retryAfterSeconds() {
        return active ? retryAfterSeconds : 0;
    }

    /**
     * The end the administration told, in milliseconds since the epoch; 0 when it did not say, or when the server is
     * not under maintenance. Read from the listener to show it.
     */
    public long until() {
        return active ? until : 0;
    }

    /** Plugs the listener of the changes; {@code null} unplugs. */
    public void listener(@Nullable listener listener) {
        this.listener = listener;
    }

    /**
     * Wraps a transport so that every answer is looked at: a host that builds its own {@link restAccounts} passes
     * its transport through here too, so that a refused login says "maintenance" as well.
     */
    httpCall watch(httpCall network) {
        return new httpCall() {
            @Override
            public httpResponse post(String url, Map<String, String> headers, Map<String, String> form) {
                return seen(network.post(url, headers, form));
            }

            @Override
            public httpResponse request(String method, String url, Map<String, String> headers,
                                        @Nullable String jsonBody) {
                return seen(network.request(method, url, headers, jsonBody));
            }

            // the export of groups (HiF EXPORT.md): a 503 of the maintenance starts it, any other answer ends it
            @Override
            public downloadResponse download(String url, Map<String, String> headers, Map<String, String> form,
                                             OutputStream sink) {
                final downloadResponse response = network.download(url, headers, form, sink);
                if (response.code() != 0) seen(new httpResponse(response.code(), response.body(), response.retryAfter()));
                return response;
            }
        };
    }

    /** One answer: a maintenance refusal starts (or keeps) the state, any other answer of the server ends it. */
    httpCall.httpResponse seen(httpCall.httpResponse response) {
        if (response == null || response.networkDown()) return response;
        if (response.code() == 503) {
            final long retryAfter = maintenanceRetryAfter(response.body());
            if (retryAfter >= 0) {
                set(true, retryAfter, maintenanceUntil(response.body()));
                return response;
            }
        }
        set(false, 0, 0);
        return response;
    }

    /** The stream was closed: by HiF for its maintenance, or for anything else (which says nothing about it). */
    void streamClosed(int code, @Nullable String reason) {
        if (code == 1013 && REASON.equals(reason)) set(true, retryAfterSeconds, until);
    }

    /** The stream opened: the server serves again. */
    void streamOpened() {
        set(false, 0, 0);
    }

    private void set(boolean nowActive, long retryAfter, long end) {
        final boolean changed;
        synchronized (this) {
            changed = active != nowActive;
            active = nowActive;
            retryAfterSeconds = nowActive ? Math.max(0, retryAfter) : 0;
            until = nowActive ? Math.max(0, end) : 0;
        }
        final listener current = listener;
        if (changed && current != null) {
            try {
                current.changed(nowActive, retryAfterSeconds);
            } catch (RuntimeException ignored) {
                // a host's listener must not break the call that brought the news
            }
        }
    }

    /** The {@code until} of a maintenance body: the end told, 0 when absent or unreadable. */
    static long maintenanceUntil(@Nullable String body) {
        if (maintenanceRetryAfter(body) < 0) return 0;
        try {
            final JsonObject object = JsonParser.parseString(body).getAsJsonObject();
            return object.has("until") ? Math.max(0, object.get("until").getAsLong()) : 0;
        } catch (RuntimeException unreadable) {
            return 0;
        }
    }

    /** The {@code retryAfter} of a maintenance body (0 when absent), or -1 when the body is not one. */
    static long maintenanceRetryAfter(@Nullable String body) {
        if (body == null || body.isBlank()) return -1;
        try {
            final JsonElement parsed = JsonParser.parseString(body);
            if (!parsed.isJsonObject()) return -1;
            final JsonObject object = parsed.getAsJsonObject();
            if (!object.has("error") || !ERROR.equals(object.get("error").getAsString())) return -1;
            return object.has("retryAfter") ? Math.max(0, object.get("retryAfter").getAsLong()) : 0;
        } catch (RuntimeException notJson) {
            return -1;
        }
    }
}
