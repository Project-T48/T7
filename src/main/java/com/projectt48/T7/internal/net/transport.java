/*
 *
 */
package com.projectt48.T7.internal.net;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.projectt48.T7.internal.net.httpCall;
import com.projectt48.T7.interfaces.incidentListener;
import com.projectt48.T7.interfaces.sessionStorage;
import com.projectt48.T7.records.renewalOutcome;
import com.projectt48.T7.records.serverResponse;
import org.jspecify.annotations.Nullable;

import java.io.OutputStream;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;

/**
 * The only place in T7 that talks to the server.
 *
 * <h2>What a call goes through</h2>
 * Each parameter is encrypted separately, the request carries the session token, the answer is decrypted then
 * stripped of its envelope. An application sees none of this: it calls a method and receives a {@link
 * serverResponse}.
 *
 * <h2>What the transport does not protect</h2>
 * Vector's encryption is here <strong>symmetric only</strong>: the key travels in the payload. Confidentiality on the
 * wire therefore comes from TLS, and from it alone — an {@code http://} address cancels the protection. {@link
 * #verifierAdresse} is what recalls this, by refusing to build a transport on an address in clear.
 */
public final class transport {

    /** The header that carries the session token, as the server's filter expects it. */
    public static final String HEADER_TOKEN = "token";

    private final String baseUrl;
    private final sessionStorage session;
    private final httpCall network;

    /** The payload's encryption: vector's in production; the identity in a test, where vector returns nothing. */
    private final UnaryOperator<String> encrypt;
    private final UnaryOperator<String> decrypt;

    public transport(String baseUrl, sessionStorage session, httpCall network) {
        this(baseUrl, session, network, encryption::encrypt, encryption::decryptOrThrow);
    }

    /** Who receives the technical incidents; no one by default. */
    /** What reopens a T10 session ({@code t10r_} token); {@code null} as long as the host has plugged none in. */
    private volatile @Nullable Supplier<renewalOutcome> restRenewal;

    private volatile incidentListener incidents = (path, reason, detail) -> {
    };

    /** Plugs in the listener of technical incidents ({@code null}: no one any more). */
    public void incidents(@Nullable incidentListener listener) {
        incidents = listener != null ? listener : (path, reason, detail) -> {
        };
    }

    /** For tests only: the payload goes in clear, which lets answers written in advance be read. */
    transport(String baseUrl, sessionStorage session, httpCall network,
              UnaryOperator<String> encrypt, UnaryOperator<String> decrypt) {
        this.baseUrl = checkAddress(baseUrl);
        this.session = session;
        this.network = network;
        this.encrypt = encrypt;
        this.decrypt = decrypt;
    }

    /**
     * Calls an entry point of the server.
     *
     * @param chemin     the path, without a leading slash — {@code selectUser}, {@code insertCompte}
     * @param parametres the parameters in clear; each is encrypted before the sending
     */
    public serverResponse call(String chemin, Map<String, String> parameters) {
        final String token = session.sessionToken();
        final httpCall.httpResponse response = exchange(chemin, parameters, token);
        if (response.code() != 401) return read(chemin, response);

        // The server no longer recognises the session (restart, expiry): it is reopened with the renewal token, then
        // the call is replayed once. Replaying it is without risk: a 401 comes from the server's filter, before the
        // request is executed.
        // Each way out is told with HiF's reason and how the renewal went (HiF JOURNAL-CONNEXION.md, D): the same
        // word « session » came from six places, with no line to say which.
        final String refused = "HTTP 401 de HiF (" + refusalOf(response) + ")";
        return switch (renew(token)) {
            case RENEWED -> {
                final httpCall.httpResponse again = exchange(chemin, parameters, session.sessionToken());
                if (again.code() != 401) yield read(chemin, again);
                session.sessionToken(null);
                yield incident(chemin, serverResponse.REASON_SESSION,
                        "HTTP 401 encore après le renouvellement (" + refusalOf(again) + ")");
            }
            // the session is lost, but the server could not say whether it can be reopened: this is not a sign-out
            // yet, the next call will try again
            case UNAVAILABLE -> incident(chemin, serverResponse.REASON_NETWORK, refused + ", renouvellement injoignable");
            case REFUSED -> incident(chemin, serverResponse.REASON_SESSION, refused + ", renouvellement refusé");
            case NONE -> incident(chemin, serverResponse.REASON_SESSION,
                    refused + ", aucun renouvellement possible (pas de jeton, ou rouverture de T10 non branchée)");
        };
    }

    /**
     * Calls an entry point with a given token, without renewal: a single request, as is. Serves to revoke a session
     * whose storage has already been emptied ({@code accounts.revoke}).
     */
    public serverResponse callWithToken(String chemin, Map<String, String> parameters, @Nullable String token) {
        return read(chemin, exchange(chemin, parameters, token));
    }

    /**
     * Reopens the session the server has just refused, with the renewal token.
     *
     * <p><strong>One reopening at a time</strong>: when the session drops, all the calls in flight receive their 401
     * together. The first renews; the following ones, waiting on this lock, find a session token different from the
     * one that was refused to them and go on with it. Without this, the second would present a renewal token already
     * used, which the server takes for a theft: it then revokes the whole family, and the user is signed out of this
     * device.
     *
     * <p>The refused session token is erased in every case; the renewal token only is on an explicit refusal by the
     * server ({@value #REASON_RENEWAL_REFUSED}) — a failure or a network that is down keeps it for next time.
     *
     * @param rejectedToken the session token the server refused ({@code null} if the call carried none)
     */
    public synchronized renewalOutcome renew(@Nullable String rejectedToken) {
        final String current = session.sessionToken();
        if (current != null && !current.isBlank() && !current.equals(rejectedToken)) {
            return renewalOutcome.RENEWED;
        }
        session.sessionToken(null);

        final String renewalToken = session.renewalToken();
        if (renewalToken == null || renewalToken.isBlank()) return renewalOutcome.NONE;
        // a T10 token is only presented to T10-rest: HiF would take it for unknown and it would be erased
        if (renewalToken.startsWith(REST_RENEWAL_PREFIX)) {
            final Supplier<renewalOutcome> rest = restRenewal;
            return rest != null ? rest.get() : renewalOutcome.NONE;
        }

        final Map<String, String> parameters = new LinkedHashMap<>();
        parameters.put("renewalToken", renewalToken);
        parameters.put("deviceToken", session.deviceToken());
        final serverResponse response = read(ROUTE_RENEW, exchange(ROUTE_RENEW, parameters, null));
        if (!response.successful()) {
            if (REASON_RENEWAL_REFUSED.equals(response.reason())) {
                session.renewalToken(null);
                return renewalOutcome.REFUSED;
            }
            return renewalOutcome.UNAVAILABLE;
        }

        final renewedSession renewed = renewedSession.read(response.data());
        if (renewed == null) return renewalOutcome.UNAVAILABLE;
        // the new renewal token first: the old one is already consumed on the server side
        session.renewalToken(renewed.renewalToken());
        session.sessionToken(renewed.token());
        return renewalOutcome.RENEWED;
    }

    /** The prefix of T10-rest's renewal tokens. */
    public static final String REST_RENEWAL_PREFIX = "t10r_";

    /**
     * Plugs in the reopening of T10's sessions ({@code restAccounts::reopen}): called under the same lock as HiF's,
     * it keeps the rule of a single renewal at a time.
     */
    public void restRenewal(@Nullable Supplier<renewalOutcome> renewal) {
        this.restRenewal = renewal;
    }

    /** The entry point that reopens a session. */
    public static final String ROUTE_RENEW = "renewSession";
    /** The server's reason when it refuses a renewal token (unknown, expired, already used, revoked). */
    public static final String REASON_RENEWAL_REFUSED = "renewalRefused";

    /** What {@code renewSession} returns: the new session and the token that will reopen it next time. */
    private record renewedSession(String token, String renewalToken) {
        static @Nullable renewedSession read(@Nullable String data) {
            if (data == null) return null;
            try {
                final var sessions = JsonParser.parseString(data).getAsJsonObject().getAsJsonArray("Session");
                if (sessions == null || sessions.isEmpty()) return null;
                final JsonObject first = sessions.get(0).getAsJsonObject();
                final String token = first.has("token") && !first.get("token").isJsonNull()
                        ? first.get("token").getAsString() : null;
                final String renewal = first.has("renewalToken") && !first.get("renewalToken").isJsonNull()
                        ? first.get("renewalToken").getAsString() : null;
                if (token == null || token.isBlank() || renewal == null || renewal.isBlank()) return null;
                return new renewedSession(token, renewal);
            } catch (RuntimeException unreadable) {
                return null;
            }
        }
    }

    /** A request: parameters encrypted one by one, session token as a header if there is one. */
    private httpCall.httpResponse exchange(String chemin, Map<String, String> parameters, @Nullable String token) {
        return network.post(baseUrl + chemin, headers(token), form(parameters));
    }

    /** The fields of a request, each encrypted on its own; a field without value is left out. */
    private Map<String, String> form(Map<String, String> parameters) {
        final Map<String, String> form = new LinkedHashMap<>();
        for (Map.Entry<String, String> parametre : parameters.entrySet()) {
            if (parametre.getValue() == null) continue;
            form.put(parametre.getKey(), encrypt.apply(parametre.getValue()));
        }
        return form;
    }

    /** The headers of a request: the session token, when there is one. */
    private static Map<String, String> headers(@Nullable String token) {
        final Map<String, String> headers = new LinkedHashMap<>();
        if (token != null && !token.isBlank()) {
            headers.put(HEADER_TOKEN, token);
        }
        return headers;
    }

    /**
     * Calls a route whose answer is a file, not the encrypted envelope of the others (HiF {@code exportGroups}): the
     * fields encrypted one by one and the session token in its header, as {@link #call} sends them, the body copied into
     * {@code sink}. A 401 renews the session once and tries again, as {@link #call} does: TokenFilter refused before
     * anything was written. No answer, a lost session, another server and a refusal go to the incident listener too.
     *
     * @param sink where the file goes; flushed, never closed
     */
    public httpCall.downloadResponse download(String chemin, Map<String, String> parameters, OutputStream sink) {
        final String token = session.sessionToken();
        final httpCall.downloadResponse response = network.download(baseUrl + chemin, headers(token), form(parameters), sink);
        if (response.code() != 401) return reported(chemin, response);

        final String refused = "HTTP 401 from HiF (" + refusalOf(new httpCall.httpResponse(401, response.body())) + ")";
        return switch (renew(token)) {
            case RENEWED -> {
                final httpCall.downloadResponse again = network.download(baseUrl + chemin,
                        headers(session.sessionToken()), form(parameters), sink);
                if (again.code() != 401) yield reported(chemin, again);
                session.sessionToken(null);
                incident(chemin, serverResponse.REASON_SESSION, "HTTP 401 again after the renewal");
                yield again;
            }
            case UNAVAILABLE -> {
                incident(chemin, serverResponse.REASON_NETWORK, refused + ", renewal unreachable");
                yield httpCall.downloadResponse.networkError();
            }
            case REFUSED -> {
                incident(chemin, serverResponse.REASON_SESSION, refused + ", renewal refused");
                yield response;
            }
            case NONE -> {
                incident(chemin, serverResponse.REASON_SESSION, refused + ", no renewal possible");
                yield response;
            }
        };
    }

    /** Tells the incident listener what went wrong with a download, and gives the answer back as it is. */
    private httpCall.downloadResponse reported(String path, httpCall.downloadResponse response) {
        if (response.code() == 0) {
            incident(path, serverResponse.REASON_NETWORK, "server unreachable");
        } else if (response.code() == 421) {
            incident(path, serverResponse.REASON_WRONG_SERVER, response.body());
        } else if (response.code() < 200 || response.code() >= 300) {
            incident(path, "http-" + response.code(), response.body());
        }
        return response;
    }

    /** Reads an answer: network, session, HTTP code, then decrypted envelope. */
    private serverResponse read(String path, httpCall.httpResponse response) {
        if (response.networkDown()) {
            return incident(path, serverResponse.REASON_NETWORK, "serveur injoignable");
        }
        if (response.code() == 401) {
            return incident(path, serverResponse.REASON_SESSION, "HTTP 401 de HiF (" + refusalOf(response) + ")");
        }
        if (response.code() == 421) {
            // another server than the one meant (HiF OriginFilter): never read as this server's answer
            return incident(path, serverResponse.REASON_WRONG_SERVER, response.body());
        }
        if (ExclusionWatch.refused(response.code(), response.body()) >= 0) {
            return incident(path, serverResponse.REASON_EXCLUDED, response.body());
        }
        if (response.code() == 429 && response.body() != null
                && serverResponse.REASON_BUSY.equals(response.body().strip())) {
            // HiF's door counts every call of an account (Aegis, HiF DEFENSE.md §7): the host waits and calls again;
            // another 429 (too many deletions) stays "http-429"
            return incident(path, serverResponse.REASON_BUSY, "HTTP 429 de HiF (Aegis), Retry-After "
                    + (response.retryAfter() == null ? "absent" : response.retryAfter() + " s"));
        }
        if (!response.successful() || response.body() == null) {
            return incident(path, "http-" + response.code(), response.body() == null ? "réponse vide" : null);
        }

        final String plain;
        try {
            plain = decrypt.apply(response.body());
        } catch (RuntimeException e) {
            return incident(path, serverResponse.REASON_UNDECRYPTABLE, describe(e));
        }
        if (plain == null) {
            return incident(path, serverResponse.REASON_UNDECRYPTABLE, "réponse vide une fois déchiffrée");
        }
        return unwrap(path, plain);
    }

    /** An incident: the listener receives the detail, the caller the reason. */
    private serverResponse incident(String path, String reason, @Nullable String detail) {
        try {
            incidents.incident(path, reason, detail);
        } catch (RuntimeException ignored) {
            // a listener that fails does not change the answer
        }
        return serverResponse.failure(reason);
    }

    /**
     * HiF's reason for a 401 ({@code TokenFilter} writes it as the body since HiF beta-74: {@code SESSION_EXPIRED},
     * {@code noToken}…), or « motif non dit » for an older HiF, whose body is an error page.
     */
    static String refusalOf(httpCall.httpResponse response) {
        final String body = response.body() == null ? "" : response.body().strip();
        return REFUSAL.matcher(body).matches() ? body : "motif non dit";
    }

    private static final java.util.regex.Pattern REFUSAL = java.util.regex.Pattern.compile("[A-Za-z0-9_]{1,40}");

    /** The exception and its causes, on one line: « fileFormatException: Paramètres de chiffrement absents. ». */
    static String describe(Throwable error) {
        final StringBuilder text = new StringBuilder();
        Throwable current = error;
        for (int depth = 0; current != null && depth < 4; depth++, current = current.getCause()) {
            if (depth > 0) text.append(" ← ");
            text.append(current.getClass().getSimpleName());
            if (current.getMessage() != null) text.append(": ").append(current.getMessage());
            if (current.getCause() == current) break;
        }
        return text.length() > 400 ? text.substring(0, 400) + "…" : text.toString();
    }

    /**
     * Opens the {@code T8_value} envelope and reads the request's state.
     *
     * <p>The form comes from the server and is not discussed here: {@code StateRequest} carries the state, the rest
     * of the object carries the data. T7 returns the whole object, leaving it to the caller to read the array that
     * interests it.
     */
    private serverResponse unwrap(String path, String plain) {
        try {
            final JsonObject root = JsonParser.parseString(plain).getAsJsonObject();
            final JsonObject value = root.getAsJsonObject("T8_value");
            if (value == null) return incident(path, serverResponse.REASON_MALFORMED, "pas d'objet T8_value");

            final var states = value.getAsJsonArray("StateRequest");
            if (states == null || states.isEmpty()) {
                return incident(path, serverResponse.REASON_MALFORMED, "pas de StateRequest");
            }

            final JsonObject status = states.get(0).getAsJsonObject();
            final boolean successful = status.has("state") && status.get("state").getAsInt() == 1;
            if (successful) {
                return serverResponse.success(value.toString());
            }
            final String reason = status.has("error") && !status.get("error").isJsonNull()
                    ? status.get("error").getAsString() : "unknown";
            if (serverResponse.REASON_SESSION.equals(reason)) {
                // not an ordinary refusal: a session lost as the answer of a servlet (HiF JOURNAL-CONNEXION.md, D)
                return incident(path, reason, "réponse de HiF : la servlet n'a trouvé aucune session vérifiée");
            }
            return serverResponse.failure(reason);

        } catch (Exception e) {
            return incident(path, serverResponse.REASON_MALFORMED, describe(e));
        }
    }

    /**
     * Refuses an address in clear. The payload's encryption does not replace TLS here: the symmetric key travels with
     * it, so an unencrypted address exposes everything.
     */
    public static String checkAddress(@Nullable String url) {
        if (url == null || url.isBlank()) {
            throw new IllegalArgumentException("Une adresse de server est requise.");
        }
        if (!url.startsWith("https://")) {
            throw new IllegalArgumentException(
                    "Adresse refusée : T7 exige HTTPS. La charge chiffrée transporte sa propre clé, "
                            + "c'est TLS qui la protège — " + url);
        }
        return url.endsWith("/") ? url : url + "/";
    }
}
