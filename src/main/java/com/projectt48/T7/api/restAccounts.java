/*
 *
 */
package com.projectt48.T7.api;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.projectt48.T7.internal.net.httpCall;
import com.projectt48.T7.interfaces.incidentListener;
import com.projectt48.T7.interfaces.sessionStorage;
import com.projectt48.T7.internal.net.transport;
import com.projectt48.T7.records.loginStep;
import com.projectt48.T7.records.renewalOutcome;
import com.projectt48.T7.records.result;
import com.projectt48.T7.records.serverResponse;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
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

    /** The prefix of the paths given to the {@link incidentListener}: {@code t10-rest/login}, {@code t10-rest/session}… */
    public static final String INCIDENT_PREFIX = "t10-rest/";

    private final String realmUrl;
    private final sessionStorage session;
    private final httpCall network;

    private volatile incidentListener incidents = (path, reason, detail) -> {
    };

    /**
     * @param baseUrl adresse du serveur, en HTTPS (la même que celle du {@code clientT7})
     * @param realmId le realm de T10 où l'on se connecte
     */
    restAccounts(String baseUrl, String realmId, sessionStorage session, httpCall network) {
        if (realmId == null || !REALM_ID.matcher(realmId).matches()) {
            throw new IllegalArgumentException("Identifiant de realm refusé : " + realmId);
        }
        this.realmUrl = transport.checkAddress(baseUrl) + "t10/rest/v1/realms/" + realmId + "/";
        this.session = session;
        this.network = network;
    }

    /**
     * Plugs the listener of the refusals of T10-rest ({@code null}: nobody). Each refusal arrives with its path
     * ({@code t10-rest/login}…), the reason given to the caller and what T10 said: the HTTP status and the problem code,
     * or the shape of an unreadable answer. Never a token, a password, an email, a code nor the body itself (HiF
     * JOURNAL-CONNEXION.md, C: a refused login left no trace on the phone but its final reason).
     */
    public void incidents(@Nullable incidentListener listener) {
        incidents = listener != null ? listener : (path, reason, detail) -> {
        };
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
        return read("login", post("login", body));
    }

    /** Donne le code du second facteur d'une connexion en attente. */
    public loginStep verifyOtp(String pendingId, String code) {
        final JsonObject body = new JsonObject();
        body.addProperty("pendingId", pendingId);
        body.addProperty("code", code);
        body.addProperty("rememberDevice", true);
        final String device = session.deviceToken();
        if (device != null && !device.isBlank()) body.addProperty("deviceToken", device);
        return read("login/otp", post("login/otp", body));
    }

    /**
     * Demande où en est l'étape de navigateur ({@code pollId} de {@link loginStep.Kind#BROWSER}). La réponse est
     * {@link loginStep.Kind#PENDING}, {@link loginStep.Kind#SLOW_DOWN}, {@link loginStep.Kind#EXPIRED} ou l'état
     * atteint ({@code OPEN}, {@code CONTINUE}...).
     */
    public loginStep poll(String pollId) {
        final JsonObject body = new JsonObject();
        body.addProperty("pollId", pollId);
        return read("handoff/poll", post("handoff/poll", body));
    }

    /**
     * Interroge T10 sur la session en cours.
     *
     * @return l'{@code idUser} de la session, ou le motif ({@code session} quand T10 ne la reconnaît plus : le jeton
     * rangé est alors effacé, puisque le représenter n'y changerait rien)
     */
    public result<String> session() {
        final String token = session.sessionToken();
        if (token == null || token.isBlank()) {
            tell("session", serverResponse.REASON_SESSION, "aucun jeton de session rangé : rien à présenter à T10");
            return result.failure(serverResponse.REASON_SESSION);
        }

        final httpCall.httpResponse response = send("GET", "session", bearer(token), null);
        final loginStep failure = failureOf("session", response);
        if (failure != null) return result.failure(reasonOf(failure));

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
        // un appareil déconnecté ne doit pas pouvoir rouvrir la session : T10 révoque, l'appareil oublie
        final String renewal = session.renewalToken();
        if (renewal != null && renewal.startsWith(transport.REST_RENEWAL_PREFIX)) session.renewalToken(null);
        return revoke(token);
    }

    /**
     * Ferme chez T10 une session dont le stockage a déjà été vidé (déconnexion locale faite d'abord, depuis le fil
     * d'affichage) : T10 révoque avec elle son jeton de renouvellement. Appel réseau.
     *
     * @return vrai si T10 a fermé la session ou ne la connaissait plus
     */
    public boolean revoke(@Nullable String token) {
        if (token == null || token.isBlank()) return true;
        final httpCall.httpResponse response = send("POST", "logout", bearer(token), null);
        // 204 ; 401 : T10 ne la connaissait plus, elle est donc déjà fermée
        return response.code() == 204 || response.code() == 401 || response.successful();
    }

    // =====================================================================
    // Ordres en attente à la connexion (T10-rest 0.0.171)
    // =====================================================================

    /**
     * Les clés de secours à noter ({@link loginStep#keys()}). Elles ne valent qu'une fois notées : tant que
     * {@link #keysNoted} n'est pas appelé, les mêmes reviennent à la connexion suivante.
     */
    public result<List<String>> backupKeys(String pendingId) {
        final httpCall.httpResponse response = post("orders/keys", pending(pendingId));
        final loginStep failure = failureOf("orders/keys", response);
        if (failure != null) return result.failure(reasonOf(failure));
        final JsonObject answer = object(response.body());
        if (answer == null || !answer.has("keys") || !answer.get("keys").isJsonArray()) {
            return result.failure(serverResponse.REASON_UNREADABLE);
        }
        final List<String> keys = new ArrayList<>();
        answer.getAsJsonArray("keys").forEach(key -> keys.add(key.getAsString()));
        return result.success(List.copyOf(keys));
    }

    /** Dit à T10 que la personne a noté ses clés de secours. */
    public result<Boolean> keysNoted(String pendingId) {
        final loginStep failure = failureOf("orders/keys/noted", post("orders/keys/noted", pending(pendingId)));
        return failure != null ? result.failure(reasonOf(failure)) : result.success(true);
    }

    /**
     * Récupère l'export de données prêt ({@code exportData} dans {@link loginStep#offered()}).
     *
     * @param format {@code JSON}, ou un autre format que T10 propose
     * @return le contenu de l'export
     */
    public result<String> export(String pendingId, String format) {
        final JsonObject body = pending(pendingId);
        body.addProperty("format", format);
        final httpCall.httpResponse response = post("orders/export", body);
        final loginStep failure = failureOf("orders/export", response);
        if (failure != null) return result.failure(reasonOf(failure));
        final JsonObject answer = object(response.body());
        final String content = answer != null ? text(answer, "content") : null;
        return content != null ? result.success(content) : result.failure(serverResponse.REASON_UNREADABLE);
    }

    /**
     * Confirme un effacement prêt (un ordre de {@link loginStep#offered()} autre que {@code exportData}). La réponse est
     * {@link loginStep.Kind#ERASED} : la connexion s'arrête là.
     */
    public loginStep erase(String pendingId, String order) {
        final JsonObject body = pending(pendingId);
        body.addProperty("order", order);
        body.addProperty("confirm", true);
        return read("orders/erase", post("orders/erase", body));
    }

    /** Retire un ordre en attente (un effacement que la personne ne veut plus). */
    public result<Boolean> withdraw(String pendingId, String order) {
        final JsonObject body = pending(pendingId);
        body.addProperty("order", order);
        final loginStep failure = failureOf("orders/withdraw", post("orders/withdraw", body));
        return failure != null ? result.failure(reasonOf(failure)) : result.success(true);
    }

    /** Les ordres sont passés : T10 rend l'état suivant ({@code OPEN} le plus souvent). */
    public loginStep ordersDone(String pendingId) {
        return read("orders/done", post("orders/done", pending(pendingId)));
    }

    // =====================================================================
    // Renouvellement sans mot de passe (T10-rest, jeton t10r_)
    // =====================================================================

    /**
     * Rouvre une session avec le jeton de renouvellement {@code t10r_} rangé à la connexion : sans mot de passe ni
     * second facteur. Le jeton est à usage unique ; la réponse {@code OPEN} range la nouvelle session et le nouveau
     * jeton de renouvellement. Si le compte doit quelque chose, la réponse est l'état d'arrivée ({@code ORDERS},
     * {@code BROWSER}), jamais une session. Un refus de T10 sur le jeton (copié, révoqué, connexions coupées) l'efface.
     *
     * <p>T10-rest 0.0.172 : {@code POST session/renew} avec le seul
     * jeton {@code renewToken} (T10-rest 0.0.172, refus {@code RENEWAL_REFUSED}).
     */
    public loginStep renew() {
        final String renewal = session.renewalToken();
        if (renewal == null || renewal.isBlank()) {
            tell("session/renew", serverResponse.REASON_SESSION, "aucun jeton de renouvellement rangé");
            return loginStep.failed(serverResponse.REASON_SESSION);
        }
        final JsonObject body = new JsonObject();
        body.addProperty("renewToken", renewal);
        final httpCall.httpResponse response = post("session/renew", body);
        // T10 dépense le jeton dès qu'il le reconnaît, quoi qu'il arrive ensuite (ordres, étape de navigateur, code,
        // blocage, refus) : seule une réponse OPEN en donne un nouveau, rangé par read(). Représenter l'ancien le ferait
        // passer pour une copie. Une panne (5xx), un délai ou trop de demandes le gardent pour la prochaine fois.
        if (answered(response)) session.renewalToken(null);
        return read("session/renew", response);
    }

    /**
     * {@link #renew()} dans les mots du {@link transport} : c'est ce qu'il appelle quand une session T10 tombe en plein
     * appel ({@link transport#restRenewal}). Un état d'arrivée (ordres, navigateur, second facteur) ne rouvre rien
     * sans la personne : la session reste fermée, l'application la renverra à l'écran de connexion.
     */
    public renewalOutcome reopen() {
        final String before = session.renewalToken();
        if (before == null || before.isBlank()) return renewalOutcome.NONE;
        final loginStep step = renew();
        if (step.open()) return renewalOutcome.RENEWED;
        if (step.failed()) {
            return session.renewalToken() == null ? renewalOutcome.REFUSED : renewalOutcome.UNAVAILABLE;
        }
        return renewalOutcome.REFUSED;
    }

    /** T10 a traité la demande (réponse 2xx ou refus 4xx), et non une panne passagère qui a pu l'arrêter avant. */
    private static boolean answered(httpCall.httpResponse response) {
        if (response.networkDown()) return false;
        final int code = response.code();
        return code < 500 && code != 408 && code != 429;
    }

    private static JsonObject pending(String pendingId) {
        final JsonObject body = new JsonObject();
        body.addProperty("pendingId", pendingId);
        return body;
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

    private loginStep read(String path, httpCall.httpResponse response) {
        final loginStep failure = failureOf(path, response);
        if (failure != null) return failure;

        final JsonObject answer = object(response.body());
        final String state = answer != null ? text(answer, "state") : null;
        if (state == null) {
            return unreadable(path, "HTTP " + response.code() + ", "
                    + (answer != null ? "réponse JSON sans état" : shapeOf(response.body())));
        }

        final String pendingId = text(answer, "pendingId");
        switch (state) {
            case "OPEN": {
                final String token = text(answer, "token");
                // une connexion ouverte sans jeton ne donnerait aucune session : mieux vaut le dire
                if (token == null || token.isBlank()) return unreadable(path, "état OPEN sans jeton");
                session.sessionToken(token);
                final String device = text(answer, "deviceToken");
                if (device != null) session.deviceToken(device);
                // le jeton de renouvellement t10r_, à usage unique : il remplace le précédent
                final String renewal = text(answer, "renewToken");
                if (renewal != null && !renewal.isBlank()) session.renewalToken(renewal);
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
            case "ORDERS": {
                final JsonObject browser = answer.has("browser") && answer.get("browser").isJsonObject()
                        ? answer.getAsJsonObject("browser") : null;
                final List<String> offered = new ArrayList<>();
                if (answer.has("offered") && answer.get("offered").isJsonArray()) {
                    answer.getAsJsonArray("offered").forEach(order -> offered.add(order.getAsString()));
                }
                final boolean keys = answer.has("keys") && answer.get("keys").isJsonPrimitive()
                        && answer.get("keys").getAsBoolean();
                return new loginStep(loginStep.Kind.ORDERS, pendingId,
                        browser != null ? text(browser, "pollId") : null,
                        browser != null ? text(browser, "code") : null,
                        browser != null ? text(browser, "verificationUri") : null,
                        browser != null ? text(browser, "verificationUriComplete") : null,
                        browser != null ? interval(browser) : loginStep.DEFAULT_INTERVAL_SECONDS, null,
                        keys, offered, null);
            }
            case "ERASED":
                return new loginStep(loginStep.Kind.ERASED, null, null, null, null, null, 0, null,
                        false, List.of(), text(answer, "order"));
            case "PENDING":
                return new loginStep(loginStep.Kind.PENDING, null, null, null, null, null, interval(answer), null);
            case "SLOW_DOWN":
                return new loginStep(loginStep.Kind.SLOW_DOWN, null, null, null, null, null, interval(answer), null);
            case "EXPIRED":
                return loginStep.of(loginStep.Kind.EXPIRED);
            default:
                return unreadable(path, "état inconnu de T7 : " + clip(state));
        }
    }

    /** An answer T7 cannot read, told to the listener. */
    private loginStep unreadable(String path, String detail) {
        tell(path, serverResponse.REASON_UNREADABLE, detail);
        return loginStep.failed(serverResponse.REASON_UNREADABLE);
    }

    /** Tells the listener; a failing listener changes nothing. */
    private void tell(String path, String reason, @Nullable String detail) {
        try {
            incidents.incident(INCIDENT_PREFIX + path, reason, detail);
        } catch (RuntimeException ignored) {
            // un écouteur qui tombe ne change pas la réponse
        }
    }

    /**
     * The shape of a body that is no problem JSON, never its content: an HTML page is what a server without T10-rest
     * (or a realm not « Joignable en REST », or a proxy) answers.
     */
    static String shapeOf(@Nullable String body) {
        if (body == null || body.isBlank()) return "corps vide";
        final String start = body.stripLeading();
        if (start.startsWith("<")) {
            return "page HTML et non du JSON (T10-rest absent, realm pas « Joignable en REST », ou proxy ?)";
        }
        return object(body) != null ? "réponse JSON sans code" : "corps non JSON";
    }

    private static String clip(String text) {
        final String plain = text.replaceAll("[^A-Za-z0-9_-]", "?");
        return plain.length() > 40 ? plain.substring(0, 40) + "…" : plain;
    }

    /**
     * Le refus que porte une réponse, ou {@code null} si la réponse est un succès. Un refus de T10 est un
     * {@code application/problem+json} (RFC 9457) dont {@code code} est stable ; il est ramené aux mots de
     * {@code accounts.login} pour que l'application n'ait qu'un vocabulaire.
     */
    private @Nullable loginStep failureOf(String path, httpCall.httpResponse response) {
        if (response.networkDown()) {
            // the exception itself is in the host's journal (T8: httpCallOkHttp, tag T7-http)
            tell(path, serverResponse.REASON_NETWORK, "aucune réponse du serveur");
            return loginStep.failed(serverResponse.REASON_NETWORK);
        }
        if (response.successful()) return null;

        final JsonObject problem = object(response.body());
        final String code = problem != null ? text(problem, "code") : null;
        final String reason = reasonOf(code, response.code());
        // T10's own word, for the journal: the status and the stable code, never the body
        tell(path, reason, "HTTP " + response.code() + ", "
                + (code != null ? "code " + clip(code) : shapeOf(response.body())));
        if ("session".equals(reason)) {
            // T10 ne reconnaît plus ce jeton : le représenter n'y changerait rien
            session.sessionToken(null);
        }
        // un code périmé n'est pas un échec de la personne : le code de 10 minutes est à recommencer
        if ("pendingExpired".equals(reason)) return loginStep.of(loginStep.Kind.EXPIRED);
        return loginStep.failed(reason);
    }

    /** Le motif d'un échec rendu par {@link #failureOf} ; un identifiant en attente périmé n'a pas de motif à lui. */
    private static String reasonOf(loginStep failure) {
        return failure.failure() != null ? failure.failure() : "pendingExpired";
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
            // T10 doit une étape au compte (session REST ouverte mais pas encore authentifiée)
            case "ARRIVAL_DUE" -> "arrivalRequired";
            case "ORDER_REFUSED" -> "orderRefused";
            case "KEYS_NOT_NOTED" -> "keysNotNoted";
            // le serveur démarre, est en panne ou a échoué : l'application peut réessayer plus tard
            case "STARTING", "UNAVAILABLE", "SERVER_ERROR" -> "unavailable";
            // le jeton de renouvellement est inconnu, dépensé, copié (la lignée est alors révoquée) ou coupé
            case "RENEWAL_REFUSED" -> "renewalRefused";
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
