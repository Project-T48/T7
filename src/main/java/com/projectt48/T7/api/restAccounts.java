/*
 *
 */
package com.projectt48.T7.api;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.projectt48.T7.interfaces.httpCall;
import com.projectt48.T7.interfaces.sessionStorage;
import com.projectt48.T7.part.transport;
import com.projectt48.T7.records.loginStep;
import com.projectt48.T7.records.result;
import com.projectt48.T7.records.serverResponse;
import org.jspecify.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Ouvrir et fermer une session par T10-rest, les appels que T10 offre aux clients hors navigateur, sous
 * {@code /t10/rest/v1/realms/{realmId}/}.
 *
 * <h2>Ce que cela change par rapport à {@link accounts#login}</h2>
 * <ul>
 *   <li>la session est celle de <strong>T10</strong> et non plus un jeton de HiF : les règles de T10 s'y appliquent
 *       (déconnexion, changement de mot de passe, blocage, « tout déconnecter »), et elle apparaît dans
 *       <em>Mon compte → Connexions</em> ;</li>
 *   <li>T10 peut exiger une étape qu'un navigateur seul sait faire : c'est l'état
 *       {@link loginStep.Kind#BROWSER}, avec un code que la personne saisit sur une page ;</li>
 *   <li>les corps sont du JSON et non le formulaire chiffré de {@link transport} : la confidentialité tient à TLS
 *       seul, l'adresse en {@code https://} est donc exigée ({@link transport#checkAddress}) ;</li>
 *   <li>la réponse ne porte pas le profil T8 ({@code modelUserExtra}) : il se lit par un appel du serveur de HiF
 *       une fois la session ouverte.</li>
 * </ul>
 *
 * <h2>Le jeton</h2>
 * Un état {@link loginStep.Kind#OPEN} range le jeton dans le {@link sessionStorage}, comme le fait {@code accounts}.
 * Les appels de HiF le présentent dans l'en-tête {@code token} (la valeur est celle de T10, le serveur reconnaît sa
 * nature à son préfixe {@code t10s_}) ; les appels de T10-rest le présentent en {@code Authorization: Bearer}.
 *
 * <p>Ne lève pas pour un réseau coupé ou un refus : le motif est dans le {@link loginStep} ou le {@link result}.
 */
public final class restAccounts {

    /** L'en-tête qui porte le jeton aux appels de T10-rest. */
    public static final String HEADER_AUTHORIZATION = "Authorization";

    private static final String BEARER = "Bearer ";
    private static final Pattern REALM_ID = Pattern.compile("[A-Za-z0-9._-]+");

    private final String realmUrl;
    private final sessionStorage session;
    private final httpCall network;

    /**
     * @param baseUrl adresse du serveur, en HTTPS (la même que celle du {@code clientT7})
     * @param realmId le realm de T10 où l'on se connecte
     */
    public restAccounts(String baseUrl, String realmId, sessionStorage session, httpCall network) {
        if (realmId == null || !REALM_ID.matcher(realmId).matches()) {
            throw new IllegalArgumentException("Identifiant de realm refusé : " + realmId);
        }
        this.realmUrl = transport.checkAddress(baseUrl) + "t10/rest/v1/realms/" + realmId + "/";
        this.session = session;
        this.network = network;
    }

    /**
     * Ouvre une session : première étape, avec l'email et le mot de passe (en clair dans le corps, sous TLS : c'est
     * T10 qui hache).
     */
    public loginStep login(String email, String password) {
        return login(email, password, null);
    }

    /**
     * Reprend une connexion que T10 avait arrêtée ({@link loginStep.Kind#CONTINUE} : le captcha a été passé dans le
     * navigateur) avec l'identifiant en attente.
     */
    public loginStep login(String email, String password, @Nullable String pendingId) {
        final JsonObject body = new JsonObject();
        body.addProperty("email", email);
        body.addProperty("password", password);
        // l'appareil est retenu : le jeton d'appareil évite une vérification au retour suivant
        body.addProperty("rememberDevice", true);
        final String device = session.deviceToken();
        if (device != null && !device.isBlank()) body.addProperty("deviceToken", device);
        if (pendingId != null) body.addProperty("pendingId", pendingId);
        return read(post("login", body));
    }

    /** Donne le code du second facteur d'une connexion en attente. */
    public loginStep verifyOtp(String pendingId, String code) {
        final JsonObject body = new JsonObject();
        body.addProperty("pendingId", pendingId);
        body.addProperty("code", code);
        body.addProperty("rememberDevice", true);
        final String device = session.deviceToken();
        if (device != null && !device.isBlank()) body.addProperty("deviceToken", device);
        return read(post("login/otp", body));
    }

    /**
     * Demande où en est l'étape de navigateur ({@code pollId} de {@link loginStep.Kind#BROWSER}). La réponse est
     * {@link loginStep.Kind#PENDING}, {@link loginStep.Kind#SLOW_DOWN}, {@link loginStep.Kind#EXPIRED} ou l'état
     * atteint ({@code OPEN}, {@code CONTINUE}...).
     */
    public loginStep poll(String pollId) {
        final JsonObject body = new JsonObject();
        body.addProperty("pollId", pollId);
        return read(post("handoff/poll", body));
    }

    /**
     * Interroge T10 sur la session en cours.
     *
     * @return l'{@code idUser} de la session, ou le motif ({@code session} quand T10 ne la reconnaît plus : le jeton
     * rangé est alors effacé, puisque le représenter n'y changerait rien)
     */
    public result<String> session() {
        final String token = session.sessionToken();
        if (token == null || token.isBlank()) return result.failure(serverResponse.REASON_SESSION);

        final httpCall.httpResponse response = send("GET", "session", bearer(token), null);
        final loginStep failure = failureOf(response);
        if (failure != null) return result.failure(failure.failure());

        final JsonObject answer = object(response.body());
        final String idUser = answer != null ? text(answer, "idUser") : null;
        return idUser != null ? result.success(idUser) : result.failure(serverResponse.REASON_UNREADABLE);
    }

    /**
     * Ferme la session, ici et chez T10. Le jeton local est effacé quoi qu'il arrive : un réseau coupé ne doit pas
     * laisser l'application « connectée » à une session que la personne vient de fermer ; T10 la fermera à son
     * inactivité. Le jeton d'appareil est conservé (voir {@link accounts#logout}).
     *
     * @return vrai si T10 a confirmé la fermeture (ou ne connaissait déjà plus la session)
     */
    public boolean logout() {
        final String token = session.sessionToken();
        session.sessionToken(null);
        if (token == null || token.isBlank()) return true;

        final httpCall.httpResponse response = send("POST", "logout", bearer(token), null);
        // 204 ; 401 : T10 ne la connaissait plus, elle est donc déjà fermée
        return response.code() == 204 || response.code() == 401 || response.successful();
    }

    // =====================================================================
    // Lecture des réponses
    // =====================================================================

    private httpCall.httpResponse post(String path, JsonObject body) {
        return send("POST", path, Map.of(), body.toString());
    }

    private httpCall.httpResponse send(String method, String path, Map<String, String> headers,
                                       @Nullable String body) {
        return network.request(method, realmUrl + path, headers, body);
    }

    private static Map<String, String> bearer(String token) {
        final Map<String, String> headers = new LinkedHashMap<>();
        headers.put(HEADER_AUTHORIZATION, BEARER + token);
        return headers;
    }

    private loginStep read(httpCall.httpResponse response) {
        final loginStep failure = failureOf(response);
        if (failure != null) return failure;

        final JsonObject answer = object(response.body());
        final String state = answer != null ? text(answer, "state") : null;
        if (state == null) return loginStep.failed(serverResponse.REASON_UNREADABLE);

        final String pendingId = text(answer, "pendingId");
        switch (state) {
            case "OPEN": {
                final String token = text(answer, "token");
                // une connexion ouverte sans jeton ne donnerait aucune session : mieux vaut le dire
                if (token == null || token.isBlank()) return loginStep.failed(serverResponse.REASON_UNREADABLE);
                session.sessionToken(token);
                final String device = text(answer, "deviceToken");
                if (device != null) session.deviceToken(device);
                return loginStep.of(loginStep.Kind.OPEN);
            }
            case "OTP_REQUIRED":
                return new loginStep(loginStep.Kind.OTP_REQUIRED, pendingId, null, null, null, null, 0, null);
            case "CONTINUE":
                return new loginStep(loginStep.Kind.CONTINUE, pendingId, null, null, null, null, 0, null);
            case "BROWSER":
                return new loginStep(loginStep.Kind.BROWSER, pendingId, text(answer, "pollId"), text(answer, "code"),
                        text(answer, "verificationUri"), text(answer, "verificationUriComplete"),
                        interval(answer), null);
            case "PENDING":
                return new loginStep(loginStep.Kind.PENDING, null, null, null, null, null, interval(answer), null);
            case "SLOW_DOWN":
                return new loginStep(loginStep.Kind.SLOW_DOWN, null, null, null, null, null, interval(answer), null);
            case "EXPIRED":
                return loginStep.of(loginStep.Kind.EXPIRED);
            default:
                return loginStep.failed(serverResponse.REASON_UNREADABLE);
        }
    }

    /**
     * Le refus que porte une réponse, ou {@code null} si la réponse est un succès. Un refus de T10 est un
     * {@code application/problem+json} (RFC 9457) dont {@code code} est stable ; il est ramené aux mots de
     * {@code accounts.login} pour que l'application n'ait qu'un vocabulaire.
     */
    private @Nullable loginStep failureOf(httpCall.httpResponse response) {
        if (response.networkDown()) return loginStep.failed(serverResponse.REASON_NETWORK);
        if (response.successful()) return null;

        final JsonObject problem = object(response.body());
        final String code = problem != null ? text(problem, "code") : null;
        final String reason = reasonOf(code, response.code());
        if ("session".equals(reason)) {
            // T10 ne reconnaît plus ce jeton : le représenter n'y changerait rien
            session.sessionToken(null);
        }
        // un code périmé n'est pas un échec de la personne : le code de 10 minutes est à recommencer
        if ("pendingExpired".equals(reason)) return loginStep.of(loginStep.Kind.EXPIRED);
        return loginStep.failed(reason);
    }

    /** Le motif, dans les mots de {@code accounts.login}, d'un code de problème de T10-rest. */
    static String reasonOf(@Nullable String code, int status) {
        if (code == null) return "http-" + status;
        return switch (code) {
            case "INVALID_CREDENTIALS" -> "invalid";
            case "TOO_MANY_ATTEMPTS" -> "locked";
            case "ACCOUNT_BLOCKED" -> "blocked";
            case "AWAITING_VALIDATION" -> "awaitingValidation";
            case "LOGIN_DISABLED" -> "loginDisabled";
            case "LINK_REQUIRED" -> "linkRequired";
            case "PASSWORD_EXPIRED" -> "passwordExpired";
            case "REGISTRATION_INCOMPLETE" -> "registrationIncomplete";
            case "BROWSER_STEP_UNAVAILABLE" -> "browserStepUnavailable";
            case "REALM_NOT_FOUND" -> "realmNotFound";
            case "PENDING_EXPIRED" -> "pendingExpired";
            // le serveur démarre, est en panne ou a échoué : l'application peut réessayer plus tard
            case "STARTING", "UNAVAILABLE", "SERVER_ERROR" -> "unavailable";
            case "INVALID_TOKEN", "SESSION_EXPIRED", "CONNECTION_CLOSED", "UNAUTHORIZED" -> serverResponse.REASON_SESSION;
            default -> "http-" + status;
        };
    }

    private static int interval(JsonObject answer) {
        if (answer.has("interval") && answer.get("interval").isJsonPrimitive()) {
            try {
                final int seconds = answer.get("interval").getAsInt();
                if (seconds > 0) return seconds;
            } catch (NumberFormatException ignored) {
                // un intervalle illisible vaut celui par défaut
            }
        }
        return loginStep.DEFAULT_INTERVAL_SECONDS;
    }

    private static @Nullable JsonObject object(@Nullable String body) {
        if (body == null || body.isBlank()) return null;
        try {
            return JsonParser.parseString(body).getAsJsonObject();
        } catch (Exception e) {
            return null;
        }
    }

    private static @Nullable String text(JsonObject object, String field) {
        return object.has(field) && !object.get(field).isJsonNull() ? object.get(field).getAsString() : null;
    }
}
