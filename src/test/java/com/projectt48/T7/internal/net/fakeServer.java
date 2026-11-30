/*
 *
 */
package com.projectt48.T7.internal.net;

import com.projectt48.T7.internal.net.httpCall;
import com.projectt48.T7.interfaces.sessionStorage;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Pour les essais : un serveur écrit d'avance (une file de réponses par point d'entrée), un stockage de session
 * en mémoire, et un transport dont la charge passe en clair — vector ne rend rien sous le lanceur d'essais.
 */
public final class fakeServer implements httpCall {

    /** Une requête reçue : le point d'entrée, ses en-têtes, son formulaire (en clair). */
    public record request(String route, Map<String, String> headers, Map<String, String> form) {
        public String token() {
            return headers.get(transport.HEADER_TOKEN);
        }
    }

    public final List<request> requests = new ArrayList<>();
    private final Map<String, Deque<httpResponse>> answers = new HashMap<>();

    /** Ajoute une réponse à la file du point d'entrée. */
    public fakeServer answer(String route, httpResponse response) {
        answers.computeIfAbsent(route, key -> new ArrayDeque<>()).add(response);
        return this;
    }

    @Override
    public synchronized httpResponse post(String url, Map<String, String> headers, Map<String, String> form) {
        final String route = url.substring(url.lastIndexOf('/') + 1);
        requests.add(new request(route, Map.copyOf(headers), Map.copyOf(form)));
        final Deque<httpResponse> queue = answers.get(route);
        if (queue == null || queue.isEmpty()) throw new AssertionError("réponse non prévue pour " + route);
        return queue.poll();
    }

    /**
     * A download written in advance: a status, the bytes of a 2xx (cut after {@code cutAfter} bytes when it is not
     * negative), the text of a refusal, its {@code Retry-After}.
     */
    public record download(int code, byte[] bytes, int cutAfter, String body, String retryAfter) {

        public static download file(byte[] bytes) {
            return new download(200, bytes, -1, null, null);
        }

        public static download cut(byte[] bytes, int after) {
            return new download(200, bytes, after, null, null);
        }

        public static download refusal(int code, String body, String retryAfter) {
            return new download(code, new byte[0], -1, body, retryAfter);
        }

        public static download noAnswer() {
            return new download(0, new byte[0], -1, null, null);
        }
    }

    private final Map<String, Deque<download>> downloads = new HashMap<>();

    /** Adds a download to the queue of the route. */
    public fakeServer answerDownload(String route, download answer) {
        downloads.computeIfAbsent(route, key -> new ArrayDeque<>()).add(answer);
        return this;
    }

    @Override
    public synchronized downloadResponse download(String url, Map<String, String> headers, Map<String, String> form,
                                                  java.io.OutputStream sink) {
        final String route = url.substring(url.lastIndexOf('/') + 1);
        requests.add(new request(route, Map.copyOf(headers), Map.copyOf(form)));
        final Deque<download> queue = downloads.get(route);
        if (queue == null || queue.isEmpty()) throw new AssertionError("téléchargement non prévu pour " + route);
        final download answer = queue.poll();
        if (answer.code() == 0) return downloadResponse.networkError();
        if (answer.code() < 200 || answer.code() >= 300) {
            return new downloadResponse(answer.code(), 0, answer.body(), answer.retryAfter(), downloadFailure.NONE);
        }
        final int length = answer.cutAfter() >= 0 ? Math.min(answer.cutAfter(), answer.bytes().length) : answer.bytes().length;
        try {
            // in two writes, as a network gives a body
            final int half = length / 2;
            sink.write(answer.bytes(), 0, half);
            sink.write(answer.bytes(), half, length - half);
            sink.flush();
        } catch (java.io.IOException | RuntimeException refused) {
            return new downloadResponse(answer.code(), 0, null, null, downloadFailure.SINK);
        }
        return new downloadResponse(answer.code(), length, null, null,
                answer.cutAfter() >= 0 ? downloadFailure.NETWORK : downloadFailure.NONE);
    }

    public long count(String route) {
        return requests.stream().filter(request -> request.route().equals(route)).count();
    }

    /** Une réponse réussie : l'enveloppe de HiF, avec les données données (sans accolades). */
    public static httpResponse ok(String data) {
        return new httpResponse(200, "{\"T8_value\":{\"StateRequest\":[{\"state\":1}]" + (data.isEmpty() ? "" : "," + data) + "}}");
    }

    /** Un refus de HiF : état 0 et le motif. */
    public static httpResponse refused(String reason) {
        return new httpResponse(200, "{\"T8_value\":{\"StateRequest\":[{\"state\":0,\"error\":\"" + reason + "\"}]}}");
    }

    /** La réponse de {@code renewSession}. */
    public static httpResponse renewed(String token, String renewalToken) {
        return ok("\"Session\":[{\"token\":\"" + token + "\",\"renewalToken\":\"" + renewalToken + "\",\"idUser\":\"u1\"}]");
    }

    public static httpResponse status(int code) {
        return new httpResponse(code, null);
    }

    /** Le transport de ce serveur, charge en clair. */
    public transport transport(sessionStorage session) {
        return new transport("https://hif.example.com/", session, this, value -> value, value -> value);
    }

    /** Un stockage en mémoire, qui range aussi le jeton de renouvellement. */
    public static final class memory implements sessionStorage {
        public volatile String token;
        public volatile String device;
        public volatile String renewal;

        public memory(String token, String renewal) {
            this.token = token;
            this.renewal = renewal;
        }

        @Override
        public String sessionToken() {
            return token;
        }

        @Override
        public void sessionToken(String token) {
            this.token = token;
        }

        @Override
        public String deviceToken() {
            return device;
        }

        @Override
        public void deviceToken(String token) {
            this.device = token;
        }

        @Override
        public String renewalToken() {
            return renewal;
        }

        @Override
        public void renewalToken(String token) {
            this.renewal = token;
        }
    }
}
