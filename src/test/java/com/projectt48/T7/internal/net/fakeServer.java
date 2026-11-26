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
