/*
 *
 */
package com.projectt48.T7.api;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.projectt48.T6.model.modelUserExtra;
import com.projectt48.T7.interfaces.sessionStorage;
import com.projectt48.T7.internal.net.transport;
import com.projectt48.T7.records.renewalOutcome;
import com.projectt48.T7.records.serverResponse;
import com.projectt48.T7.records.result;
import org.jspecify.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Créer un compte, ouvrir une session, la fermer.
 *
 * <h2>Ce qui a changé avec T10 côté serveur</h2>
 * <ul>
 *   <li>l'{@code idUser} n'est plus fabriqué par le client : le serveur le rend à l'inscription ;</li>
 *   <li>le mot de passe part <strong>en clair dans le canal chiffré</strong>, plus en empreinte
 *       SHA-512 : c'est le serveur qui hache, avec sel et coût. Une empreinte pré-calculée
 *       traverserait la politique de mot de passe sans la respecter ;</li>
 *   <li>l'identifiant de connexion est l'email, dont le serveur impose l'unicité.</li>
 * </ul>
 *
 * <p>La connexion range elle-même le jeton de session dans le {@link sessionStorage} : tous les
 * appels suivants le présentent sans que l'appelant s'en occupe.
 */
public final class accounts {

    private final transport transport;
    private final sessionStorage session;

    accounts(transport transport, sessionStorage session) {
        this.transport = transport;
        this.session = session;
    }

    /**
     * Crée un compte et rend l'identifiant attribué par le serveur.
     *
     * @return l'{@code idUser} en cas de succès, sinon l'échec et son motif — {@code refused} si
     *         l'email est déjà pris ou le mot de passe hors politique, {@code registrationClosed}
     *         si l'inscription est fermée, {@link capacity#FULL} if this HiF takes no more accounts (the host
     *         proposes another HiF)
     */
    public result<String> create(String email, String password, String confirmation,
                                  String name, @Nullable String signature, @Nullable String urlPhoto,
                                  long birthDate, boolean read13Circles) {
        final Map<String, String> parameters = new LinkedHashMap<>();
        parameters.put("email", email);
        parameters.put("password", password);
        parameters.put("verificationPassword", confirmation);
        parameters.put("name", name);
        parameters.put("signature", signature);
        parameters.put("urlPhoto", urlPhoto);
        parameters.put("naissance", String.valueOf(birthDate));
        parameters.put("read13Circle", String.valueOf(read13Circles));

        final serverResponse response = transport.call("insertCompte", parameters);
        if (!response.successful()) return result.failure(response.reason());

        final String idUser = readText(response.data(), "Account", "idUser");
        return idUser != null ? result.success(idUser) : result.failure(serverResponse.REASON_UNREADABLE);
    }

    /**
     * Ouvre une session.
     *
     * <p>Le serveur répond une décision, pas un simple oui/non : {@code otp} demande un second
     * facteur, {@code locked} et {@code blocked} disent d'attendre, {@code invalid} refuse,
     * {@code arrivalRequired} dit qu'une étape due au compte (mot de passe à remplacer, clés de secours...)
     * se fait d'abord dans un navigateur. Le jeton de session n'est rangé que sur {@code ok} ; le jeton
     * d'appareil, lui, l'est dès que le serveur en rend un.
     */
    public result<modelUserExtra> login(String email, String password) {
        final Map<String, String> parameters = new LinkedHashMap<>();
        parameters.put("email", email);
        parameters.put("password", password);
        parameters.put("deviceToken", session.deviceToken());

        final serverResponse response = transport.call("selectUser", parameters);
        if (!response.successful()) return result.failure(response.reason());

        final JsonObject user = firstObject(response.data(), "User");
        if (user == null) return result.failure(serverResponse.REASON_UNREADABLE);

        // Le jeton d'appareil est gardé même quand la connexion est refusée pour une étape due
        // (arrivalRequired) : T10 reconnaîtra l'appareil au retour, et ne redemandera pas le second facteur.
        final String deviceToken = text(user, "deviceToken");
        if (deviceToken != null) session.deviceToken(deviceToken);

        final String decision = text(user, "auth");
        if (!"ok".equals(decision)) {
            // otp, locked, blocked, invalid, loginDisabled, systemDisabled, arrivalRequired : la décision est le motif
            return result.failure(decision != null ? decision : serverResponse.REASON_UNREADABLE);
        }

        final String token = text(user, "token");
        // une connexion acceptée sans jeton ne donnerait aucune session : mieux vaut le dire
        if (token == null || token.isBlank()) return result.failure(serverResponse.REASON_UNREADABLE);
        session.sessionToken(token);
        // absent d'un serveur qui n'en émet pas : l'ancien jeton, d'un autre compte peut-être, ne doit pas rester
        session.renewalToken(text(user, "renewalToken"));

        final String profile = text(user, "model");
        if (profile == null) return result.failure("profileMissing");
        return result.success(new Gson().fromJson(profile, modelUserExtra.class));
    }

    /**
     * Ferme la session localement : jeton de session et jeton de renouvellement sont effacés. Rien ne part sur le
     * réseau — l'appel est permis depuis le fil d'affichage. Pour que le serveur oublie aussi le jeton de
     * renouvellement (sinon une copie volée resterait valable jusqu'à son échéance), l'hôte lit les deux jetons
     * <em>avant</em> cet appel et les passe ensuite à {@link #revoke}, hors du fil d'affichage.
     *
     * <p>Le jeton d'appareil est conservé : il ne prouve pas une session, il désigne un appareil
     * déjà vu — le supprimer imposerait une vérification supplémentaire au prochain retour.
     */
    public void logout() {
        session.sessionToken(null);
        session.renewalToken(null);
    }

    /**
     * Demande au serveur d'oublier une session et son jeton de renouvellement (toute sa famille). Les jetons sont
     * donnés et non lus dans le stockage : la déconnexion locale l'a souvent déjà vidé. Appel réseau, à faire hors
     * du fil d'affichage, et sur le client du serveur qui a émis ces jetons — jamais sur celui d'un autre.
     *
     * @return succès si le serveur a répondu ; un échec n'empêche pas la déconnexion locale déjà faite
     */
    public result<Boolean> revoke(@Nullable String sessionToken, @Nullable String renewalToken) {
        if ((sessionToken == null || sessionToken.isBlank()) && (renewalToken == null || renewalToken.isBlank())) {
            return result.success(false);
        }
        final Map<String, String> parameters = new LinkedHashMap<>();
        parameters.put("renewalToken", renewalToken);
        final serverResponse response = transport.callWithToken(ROUTE_REVOKE, parameters, sessionToken);
        return response.successful() ? result.success(true) : result.failure(response.reason());
    }

    /**
     * Rouvre la session que le serveur vient de refuser à un appel fait hors de T7 (un envoi de fichier, une image
     * chargée par l'hôte avec le jeton de session). Les appels de T7 le font d'eux-mêmes.
     *
     * @param rejectedToken le jeton que le serveur a refusé
     */
    public renewalOutcome renew(@Nullable String rejectedToken) {
        return transport.renew(rejectedToken);
    }

    /** Le point d'entrée qui révoque une session et la famille de son jeton de renouvellement. */
    public static final String ROUTE_REVOKE = "revokeSession";

    /**
     * Le profil T8 du compte de la session ouverte, lu avec son jeton : ce que {@link #login} rend avec la connexion
     * par mot de passe, pour une session ouverte autrement ({@code restAccounts}, jeton {@code t10s_}). Aucun
     * paramètre : le serveur lit le compte dans le jeton.
     *
     * @return le profil, ou le motif ({@code session}, {@code profileMissing}, {@code network}...)
     */
    public result<modelUserExtra> profile() {
        final serverResponse response = transport.call(ROUTE_PROFILE, Map.of());
        if (!response.successful()) return result.failure(response.reason());
        final String profile = readText(response.data(), "User", "model");
        if (profile == null) return result.failure(serverResponse.REASON_UNREADABLE);
        return result.success(new Gson().fromJson(profile, modelUserExtra.class));
    }

    /** Le point d'entrée du profil de l'appelant. */
    public static final String ROUTE_PROFILE = "selectUserProfile";

    /**
     * @return vrai si une adresse est déjà inscrite sur ce serveur
     */
    public result<Boolean> emailTaken(String email) {
        final serverResponse response = transport.call("selectCompteExist", Map.of("email", email));
        if (!response.successful()) return result.failure(response.reason());

        final JsonObject exists = firstObject(response.data(), "Exist");
        if (exists == null || !exists.has("value")) return result.failure(serverResponse.REASON_UNREADABLE);
        return result.success(exists.get("value").getAsBoolean());
    }

    // =====================================================================
    // Lecture de l'enveloppe
    // =====================================================================

    private static @Nullable JsonObject firstObject(@Nullable String data, String key) {
        if (data == null) return null;
        try {
            final JsonObject root = JsonParser.parseString(data).getAsJsonObject();
            final var array = root.getAsJsonArray(key);
            if (array == null || array.isEmpty()) return null;
            return array.get(0).getAsJsonObject();
        } catch (Exception e) {
            return null;
        }
    }

    private static @Nullable String readText(@Nullable String data, String key, String field) {
        final JsonObject object = firstObject(data, key);
        return object != null ? text(object, field) : null;
    }

    private static @Nullable String text(JsonObject object, String field) {
        return object.has(field) && !object.get(field).isJsonNull() ? object.get(field).getAsString() : null;
    }
}
