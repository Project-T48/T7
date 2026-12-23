package com.projectt48.T7.internal.net;

import org.jspecify.annotations.Nullable;

import java.io.OutputStream;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Which contents the account reads (HiF UNDERGROUND.md §6.3): the header {@code HiF-Contents} of every answer, and the
 * closing {@code 1012 contents:<side>} of the stream of an account that changed sides. A device that was away when it
 * happened learns it at its first call.
 */
public final class ContentsWatch {

    /** The header of an answer: the side of the account that called. */
    public static final String HEADER = "HiF-Contents";
    /** The beginning of the reason of a stream closed for a change of side. */
    public static final String REASON = "contents";
    static final String UNDERGROUND = "UNDERGROUND";
    static final String EVERYONE = "T8";

    private @Nullable String side;
    private volatile @Nullable Consumer<Boolean> listener;

    public void listener(@Nullable Consumer<Boolean> told) {
        this.listener = told;
    }

    public synchronized boolean inside() {
        return UNDERGROUND.equals(side);
    }

    /** Wraps a transport: the side is read on every answer that says it. */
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
                return network.download(url, headers, form, sink);
            }
        };
    }

    private httpCall.httpResponse seen(String url, httpCall.httpResponse response) {
        if (response == null || response.networkDown()) return response;
        // an account enters: what was known was about the one before it on this device
        if (response.successful() && (url.endsWith("/selectUserProfile") || url.endsWith("/selectUser"))) forget();
        note(response.contents());
        return response;
    }

    /** The account leaves: the next one starts with nothing known. */
    public synchronized void forget() {
        side = null;
    }

    public void streamClosed(int code, @Nullable String reason) {
        if (reason != null && reason.startsWith(REASON + ":")) note(reason.substring(REASON.length() + 1));
    }

    /** The first side learned is only kept; a later one that differs is told, once. */
    private void note(@Nullable String said) {
        if (!UNDERGROUND.equals(said) && !EVERYONE.equals(said)) return;
        synchronized (this) {
            final String before = side;
            side = said;
            if (before == null || before.equals(said)) return;
        }
        final Consumer<Boolean> told = listener;
        if (told != null) told.accept(UNDERGROUND.equals(said));
    }
}
