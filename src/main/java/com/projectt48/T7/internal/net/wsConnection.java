/*
 *
 */
package com.projectt48.T7.internal.net;

import java.util.Map;

/**
 * How T7 opens a WebSocket: the seam between the stream's protocol and the engine. The only implementation is
 * {@link OkHttpNetwork}, one per {@link com.projectt48.T7.net.Network.Liveness}; the tests of T7 plug their scripted
 * connections here. T7 asks for text only: the encryption, the envelope and the typing of the events are its own work.
 */
public interface wsConnection {

    /**
     * Opens a connection.
     *
     * @param url     the complete address, in {@code wss://}
     * @param entetes the handshake headers — this is where the session token travels
     * @param ecoute  what T7 wants to know of the connection
     * @return the open connection, for sending and closing
     */
    session open(String url, Map<String, String> headers, listener listener);

    /**
     * An open connection.
     */
    interface session {

        /**
         * Sends a text message. Returns false if the connection is no longer open.
         */
        boolean send(String message);

        /**
         * Closes the connection cleanly.
         */
        void close(int code, String reason);

        /**
         * @return true as long as the connection accepts messages
         */
        boolean isOpen();
    }

    /**
     * What the transport reports to T7. The messages arrive encrypted: T7 takes care of it.
     *
     * <p>The implementation must deliver a <strong>complete</strong> message: if the transport receives a fragmented
     * text, it is up to it to put it back together before calling {@link #surMessage}. A fragment decrypted alone
     * would give nothing.
     */
    /**
     * What the host passes to {@link listener#onError} when the server answered the handshake with an HTTP code
     * instead of opening the connection — OkHttp gives it in the response of {@code onFailure}. A 401 says that the
     * session is no longer known to the server (restarted, expired): T7 reopens it with the renewal token before the
     * host tries again. A host that does not make the distinction passes the raw error: the reconnection will take
     * place, but without renewal, against a dead session.
     */
    final class refused extends RuntimeException {
        private final int status;

        public refused(int status) {
            super("handshake refusé : HTTP " + status);
            this.status = status;
        }

        /** The HTTP code of the answer to the handshake. */
        public int status() {
            return status;
        }
    }

    interface listener {

        void onOpen();

        void onMessage(String encryptedMessage);

        void onClose(int code, String reason);

        void onError(Throwable cause);
    }
}
