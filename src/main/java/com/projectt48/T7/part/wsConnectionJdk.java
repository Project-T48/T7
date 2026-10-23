/*
 *
 */
package com.projectt48.T7.part;

import com.projectt48.T7.interfaces.wsConnection;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * L'implémentation de secours du WebSocket, sur le client du JDK.
 *
 * <p><strong>Ne fonctionne pas sur Android</strong>, comme {@link httpCallJdk} : une application
 * Android fournit la sienne, sur OkHttp.
 *
 * <p>Le JDK livre les messages texte <em>par fragments</em> : {@code onText} peut être appelé
 * plusieurs fois pour un seul message, avec {@code last} à faux tant qu'il en reste. Les fragments
 * sont donc rassemblés ici avant d'être remontés — un fragment déchiffré isolément ne donnerait
 * rien.
 */
public final class wsConnectionJdk implements wsConnection {

    private final HttpClient client = HttpClient.newHttpClient();

    @Override
    public session open(String url, Map<String, String> headers, listener listener) {
        final WebSocket.Builder builder = client.newWebSocketBuilder();
        headers.forEach(builder::header);

        final WebSocket socket;
        try {
            socket = builder
                    .buildAsync(URI.create(url), new jdkListener(listener))
                    .join();
        } catch (CompletionException e) {
            // la cause (refus du handshake, hôte injoignable) est ce que l'appelant veut lire
            throw new IllegalStateException("Connexion WebSocket impossible : " + e.getCause(), e.getCause());
        }

        return new session() {
            private final AtomicBoolean open = new AtomicBoolean(true);
            private final Object sendLock = new Object();
            private CompletableFuture<?> lastSend = CompletableFuture.completedFuture(null);

            /**
             * Le JDK refuse un second {@code sendText} tant que le premier n'est pas terminé
             * ({@code IllegalStateException: Send pending}) : les envois sont chaînés.
             */
            @Override
            public boolean send(String message) {
                if (!open.get() || socket.isOutputClosed()) return false;
                synchronized (sendLock) {
                    lastSend = lastSend.handle((ignored, failure) -> null)
                            .thenCompose(ignored -> socket.sendText(message, true));
                }
                return true;
            }

            @Override
            public void close(int code, String reason) {
                if (open.compareAndSet(true, false)) {
                    socket.sendClose(code, reason);
                }
            }

            @Override
            public boolean isOpen() {
                return open.get() && !socket.isOutputClosed();
            }
        };
    }

    /**
     * Rassemble les fragments et rapporte à T7.
     */
    private static final class jdkListener implements WebSocket.Listener {

        private final wsConnection.listener listener;
        private final StringBuilder chunks = new StringBuilder();

        private jdkListener(wsConnection.listener listener) {
            this.listener = listener;
        }

        @Override
        public void onOpen(WebSocket webSocket) {
            webSocket.request(1);
            listener.onOpen();
        }

        @Override
        public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
            chunks.append(data);
            if (last) {
                final String complete = chunks.toString();
                chunks.setLength(0);
                listener.onMessage(complete);
            }
            webSocket.request(1);
            return null;
        }

        @Override
        public CompletionStage<?> onClose(WebSocket webSocket, int statusCode, String reason) {
            listener.onClose(statusCode, reason);
            return null;
        }

        @Override
        public void onError(WebSocket webSocket, Throwable error) {
            listener.onError(error);
        }
    }
}
