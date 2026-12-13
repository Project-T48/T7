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
 * Le seul endroit de T7 qui parle au serveur.
 *
 * <h2>Ce qu'un appel traverse</h2>
 * Chaque paramètre est chiffré séparément, la requête porte le jeton de session, la réponse est
 * déchiffrée puis dépouillée de son enveloppe. Une application ne voit rien de tout cela : elle
 * appelle une méthode et reçoit un {@link serverResponse}.
 *
 * <h2>Ce que le transport ne protège pas</h2>
 * Le chiffrement de vector est ici <strong>symétrique seul</strong> : la clé voyage dans la charge.
 * La confidentialité sur le fil vient donc de TLS, et de lui seul — une adresse en {@code http://}
 * annule la protection. C'est {@link #verifierAdresse} qui le rappelle, en refusant de construire
 * un transport sur une adresse en clair.
 */
public final class transport {

    /** L'en-tête qui porte le jeton de session, tel que l'attend le filtre du serveur. */
    public static final String HEADER_TOKEN = "token";

    private final String baseUrl;
    private final sessionStorage session;
    private final httpCall network;

    /** Le chiffrement de la charge : celui de vector en production ; l'identité dans un essai, où vector ne rend rien. */
    private final UnaryOperator<String> encrypt;
    private final UnaryOperator<String> decrypt;

    public transport(String baseUrl, sessionStorage session, httpCall network) {
        this(baseUrl, session, network, encryption::encrypt, encryption::decryptOrThrow);
    }

    /** Qui reçoit les incidents techniques ; personne par défaut. */
    /** Qui rouvre une session de T10 (jeton {@code t10r_}) ; {@code null} tant que l'hôte n'en a pas branché. */
    private volatile @Nullable Supplier<renewalOutcome> restRenewal;

    private volatile incidentListener incidents = (path, reason, detail) -> {
    };

    /** Branche l'écouteur des incidents techniques ({@code null} : plus personne). */
    public void incidents(@Nullable incidentListener listener) {
        incidents = listener != null ? listener : (path, reason, detail) -> {
        };
    }

    /** Pour les essais seulement : la charge passe en clair, ce qui laisse lire les réponses écrites d'avance. */
    transport(String baseUrl, sessionStorage session, httpCall network,
              UnaryOperator<String> encrypt, UnaryOperator<String> decrypt) {
        this.baseUrl = checkAddress(baseUrl);
        this.session = session;
        this.network = network;
        this.encrypt = encrypt;
        this.decrypt = decrypt;
    }

    /**
     * Appelle un point d'entrée du serveur.
     *
     * @param chemin     le chemin, sans barre oblique initiale — {@code selectUser}, {@code insertCompte}
     * @param parametres les paramètres en clair ; chacun est chiffré avant l'envoi
     */
    public serverResponse call(String chemin, Map<String, String> parameters) {
        final String token = session.sessionToken();
        final httpCall.httpResponse response = exchange(chemin, parameters, token);
        if (response.code() != 401) return read(chemin, response);

        // Le serveur ne reconnaît plus la session (redémarrage, expiration) : on la rouvre avec le jeton de
        // renouvellement, puis on rejoue l'appel une fois. Le rejouer est sans risque : un 401 vient du filtre
        // du serveur, avant que la requête ne soit exécutée.
        // Each way out is told with HiF's reason and how the renewal went (HiF JOURNAL-CONNEXION.md, D): the same word
        // « session » came from six places, with no line to say which.
        final String refused = "HTTP 401 de HiF (" + refusalOf(response) + ")";
        return switch (renew(token)) {
            case RENEWED -> {
                final httpCall.httpResponse again = exchange(chemin, parameters, session.sessionToken());
                if (again.code() != 401) yield read(chemin, again);
                session.sessionToken(null);
                yield incident(chemin, serverResponse.REASON_SESSION,
                        "HTTP 401 encore après le renouvellement (" + refusalOf(again) + ")");
            }
            // la session est perdue, mais le serveur n'a pas pu dire si elle se rouvre : ce n'est pas encore
            // une déconnexion, le prochain appel réessaiera
            case UNAVAILABLE -> incident(chemin, serverResponse.REASON_NETWORK, refused + ", renouvellement injoignable");
            case REFUSED -> incident(chemin, serverResponse.REASON_SESSION, refused + ", renouvellement refusé");
            case NONE -> incident(chemin, serverResponse.REASON_SESSION,
                    refused + ", aucun renouvellement possible (pas de jeton, ou rouverture de T10 non branchée)");
        };
    }

    /**
     * Appelle un point d'entrée avec un jeton donné, sans renouvellement : une seule requête, telle quelle.
     * Sert à révoquer une session dont le stockage a déjà été vidé ({@code accounts.revoke}).
     */
    public serverResponse callWithToken(String chemin, Map<String, String> parameters, @Nullable String token) {
        return read(chemin, exchange(chemin, parameters, token));
    }

    /**
     * Rouvre la session que le serveur vient de refuser, avec le jeton de renouvellement.
     *
     * <p><strong>Une seule rouverture à la fois</strong> : quand la session tombe, tous les appels en vol
     * reçoivent leur 401 ensemble. Le premier renouvelle ; les suivants, en attente sur ce verrou, trouvent un
     * jeton de session différent de celui qui leur a été refusé et repartent avec. Sans cela, le second
     * présenterait un jeton de renouvellement déjà employé, que le serveur prend pour un vol : il révoque
     * alors la famille entière, et l'utilisateur est déconnecté de cet appareil.
     *
     * <p>Le jeton de session refusé est effacé dans tous les cas ; le jeton de renouvellement ne l'est que sur
     * un refus explicite du serveur ({@value #REASON_RENEWAL_REFUSED}) — une panne ou un réseau coupé le garde
     * pour la prochaine fois.
     *
     * @param rejectedToken le jeton de session que le serveur a refusé ({@code null} si l'appel n'en portait pas)
     */
    public synchronized renewalOutcome renew(@Nullable String rejectedToken) {
        final String current = session.sessionToken();
        if (current != null && !current.isBlank() && !current.equals(rejectedToken)) {
            return renewalOutcome.RENEWED;
        }
        session.sessionToken(null);

        final String renewalToken = session.renewalToken();
        if (renewalToken == null || renewalToken.isBlank()) return renewalOutcome.NONE;
        // un jeton de T10 ne se présente qu'à T10-rest : HiF le prendrait pour inconnu et l'effacerait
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
        // le nouveau jeton de renouvellement d'abord : l'ancien est déjà consommé côté serveur
        session.renewalToken(renewed.renewalToken());
        session.sessionToken(renewed.token());
        return renewalOutcome.RENEWED;
    }

    /** Le préfixe des jetons de renouvellement de T10-rest. */
    public static final String REST_RENEWAL_PREFIX = "t10r_";

    /**
     * Branche la rouverture des sessions de T10 ({@code restAccounts::reopen}) : appelée sous le même verrou que
     * celle de HiF, elle garde la règle d'un seul renouvellement à la fois.
     */
    public void restRenewal(@Nullable Supplier<renewalOutcome> renewal) {
        this.restRenewal = renewal;
    }

    /** Le point d'entrée qui rouvre une session. */
    public static final String ROUTE_RENEW = "renewSession";
    /** Le motif du serveur quand il refuse un jeton de renouvellement (inconnu, périmé, déjà employé, révoqué). */
    public static final String REASON_RENEWAL_REFUSED = "renewalRefused";

    /** Ce que rend {@code renewSession} : la nouvelle session et le jeton qui la rouvrira la prochaine fois. */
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

    /** Une requête : paramètres chiffrés un à un, jeton de session en en-tête s'il y en a un. */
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

    /** Lit une réponse : réseau, session, code HTTP, puis enveloppe déchiffrée. */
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

    /** Un incident : l'écouteur reçoit le détail, l'appelant le motif. */
    private serverResponse incident(String path, String reason, @Nullable String detail) {
        try {
            incidents.incident(path, reason, detail);
        } catch (RuntimeException ignored) {
            // un écouteur qui tombe ne change pas la réponse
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

    /** L'exception et ses causes, en une ligne : « fileFormatException: Paramètres de chiffrement absents. ». */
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
     * Ouvre l'enveloppe {@code T8_value} et lit l'état de la requête.
     *
     * <p>La forme vient du serveur et n'est pas discutée ici : {@code StateRequest} porte l'état,
     * le reste de l'objet porte les données. T7 rend l'objet entier, à charge de l'appelant d'y
     * lire le tableau qui l'intéresse.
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
     * Refuse une adresse en clair. Le chiffrement de la charge ne remplace pas TLS ici : la clé
     * symétrique voyage avec elle, donc une adresse non chiffrée expose tout.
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
