/*
 *
 */
package com.projectt48.T7.part;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.projectt48.T7.interfaces.httpCall;
import com.projectt48.T7.interfaces.sessionStorage;
import com.projectt48.T7.records.serverResponse;
import org.jspecify.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.Map;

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

    public transport(String baseUrl, sessionStorage session, httpCall network) {
        this.baseUrl = checkAddress(baseUrl);
        this.session = session;
        this.network = network;
    }

    /**
     * Appelle un point d'entrée du serveur.
     *
     * @param chemin     le chemin, sans barre oblique initiale — {@code selectUser}, {@code insertCompte}
     * @param parametres les paramètres en clair ; chacun est chiffré avant l'envoi
     */
    public serverResponse call(String chemin, Map<String, String> parameters) {
        final Map<String, String> form = new LinkedHashMap<>();
        for (Map.Entry<String, String> parametre : parameters.entrySet()) {
            if (parametre.getValue() == null) continue;
            form.put(parametre.getKey(), encryption.encrypt(parametre.getValue()));
        }

        final Map<String, String> headers = new LinkedHashMap<>();
        final String token = session.sessionToken();
        if (token != null && !token.isBlank()) {
            headers.put(HEADER_TOKEN, token);
        }

        final httpCall.httpResponse response = network.post(baseUrl + chemin, headers, form);

        if (response.networkDown()) {
            return serverResponse.failure(serverResponse.REASON_NETWORK);
        }
        if (response.code() == 401) {
            // le serveur ne reconnaît plus la session : on l'efface plutôt que de la représenter
            // à chaque appel suivant
            session.sessionToken(null);
            return serverResponse.failure(serverResponse.REASON_SESSION);
        }
        if (!response.successful() || response.body() == null) {
            return serverResponse.failure("http-" + response.code());
        }

        final String plain = encryption.decrypt(response.body());
        if (plain == null) {
            return serverResponse.failure(serverResponse.REASON_UNREADABLE);
        }
        return unwrap(plain);
    }

    /**
     * Ouvre l'enveloppe {@code T8_value} et lit l'état de la requête.
     *
     * <p>La forme vient du serveur et n'est pas discutée ici : {@code StateRequest} porte l'état,
     * le reste de l'objet porte les données. T7 rend l'objet entier, à charge de l'appelant d'y
     * lire le tableau qui l'intéresse.
     */
    private serverResponse unwrap(String plain) {
        try {
            final JsonObject root = JsonParser.parseString(plain).getAsJsonObject();
            final JsonObject value = root.getAsJsonObject("T8_value");
            if (value == null) return serverResponse.failure(serverResponse.REASON_UNREADABLE);

            final var states = value.getAsJsonArray("StateRequest");
            if (states == null || states.isEmpty()) return serverResponse.failure(serverResponse.REASON_UNREADABLE);

            final JsonObject status = states.get(0).getAsJsonObject();
            final boolean successful = status.has("state") && status.get("state").getAsInt() == 1;
            if (successful) {
                return serverResponse.success(value.toString());
            }
            final String reason = status.has("error") && !status.get("error").isJsonNull()
                    ? status.get("error").getAsString() : "unknown";
            return serverResponse.failure(reason);

        } catch (Exception e) {
            return serverResponse.failure(serverResponse.REASON_UNREADABLE);
        }
    }

    /**
     * Refuse une adresse en clair. Le chiffrement de la charge ne remplace pas TLS ici : la clé
     * symétrique voyage avec elle, donc une adresse non chiffrée expose tout.
     */
    private static String checkAddress(@Nullable String url) {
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
