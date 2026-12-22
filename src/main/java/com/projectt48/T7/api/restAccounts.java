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
 * Open and close a session through T10-rest, the calls that T10 offers to clients outside a browser, under {@code
 * /t10/rest/v1/realms/{realmId}/}.
 *
 * <h2>What this changes compared with {@link accounts#login}</h2>
 * <ul>
 *   <li>the session is <strong>T10's</strong> and no longer a HiF token: T10's rules apply to it (sign-out,
 *       password change, blocking, « sign out everywhere »), and it appears in
 *       <em>Mon compte → Connexions</em>;</li>
 *   <li>T10 may require a step that only a browser can do: this is the {@link loginStep.Kind#BROWSER}
 *       state, with a code the person enters on a page;</li>
 *   <li>the bodies are JSON and not {@link transport}'s encrypted form: confidentiality rests on TLS
 *       alone, so an {@code https://} address is required ({@link transport#checkAddress});</li>
 *   <li>the answer does not carry the T8 profile ({@code modelUserExtra}): it is read through a call to
 *       the HiF server once the session is open.</li>
 * </ul>
 *
 * <h2>The token</h2>
 * An {@link loginStep.Kind#OPEN} state stores the token in the {@link sessionStorage}, as {@code accounts} does.
 * HiF's calls present it in the {@code token} header (the value is T10's, the server recognises its nature by its
 * {@code t10s_} prefix); T10-rest's calls present it as {@code Authorization: Bearer}.
 *
 * <p>Does not throw for a network that is down or a refusal: the reason is in the {@link loginStep} or the {@link
 * result}.
 */
public final class restAccounts {

    /** The header that carries the token to T10-rest's calls. */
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
     * @param baseUrl the server's address, over HTTPS (the same as the {@code clientT7}'s)
     * @param realmId the T10 realm to sign in to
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
     * Opens a session: first step, with the email and the password (in clear in the body, under TLS: T10 is what
     * hashes).
     */
    public loginStep login(String email, String password) {
        return login(email, password, null);
    }

    /**
     * Resumes a login that T10 had stopped ({@link loginStep.Kind#CONTINUE}: the captcha was passed in the browser)
     * with the pending identifier.
     */
    public loginStep login(String email, String password, @Nullable String pendingId) {
        final JsonObject body = new JsonObject();
        body.addProperty("email", email);
        body.addProperty("password", password);
        // the device is remembered: the device token avoids a check at the next return
        body.addProperty("rememberDevice", true);
        final String device = session.deviceToken();
        if (device != null && !device.isBlank()) body.addProperty("deviceToken", device);
        if (pendingId != null) body.addProperty("pendingId", pendingId);
        return read("login", post("login", body));
    }

    /** Gives the second factor code of a pending login. */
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
     * Asks where the browser step stands ({@code pollId} of {@link loginStep.Kind#BROWSER}). The answer is {@link
     * loginStep.Kind#PENDING}, {@link loginStep.Kind#SLOW_DOWN}, {@link loginStep.Kind#EXPIRED} or the state reached
     * ({@code OPEN}, {@code CONTINUE}...).
     */
    public loginStep poll(String pollId) {
        final JsonObject body = new JsonObject();
        body.addProperty("pollId", pollId);
        return read("handoff/poll", post("handoff/poll", body));
    }

    /**
     * Queries T10 about the current session.
     *
     * @return the session's {@code idUser}, or the reason ({@code session} when T10 no longer recognises it: the
     *         stored token is then erased, since presenting it again would change nothing)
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
     * Closes the session, here and at T10. The local token is erased whatever happens: a network that is down must
     * not leave the application « signed in » to a session the person has just closed; T10 will close it on
     * inactivity. The device token is kept (see {@link accounts#logout}).
     *
     * @return true if T10 confirmed the closing (or already no longer knew the session)
     */
    public boolean logout() {
        final String token = session.sessionToken();
        session.sessionToken(null);
        // a signed-out device must not be able to reopen the session: T10 revokes, the device forgets
        final String renewal = session.renewalToken();
        if (renewal != null && renewal.startsWith(transport.REST_RENEWAL_PREFIX)) session.renewalToken(null);
        return revoke(token);
    }

    /**
     * Closes at T10 a session whose storage has already been emptied (local sign-out done first, from the display
     * thread): T10 revokes its renewal token with it. Network call.
     *
     * @return true if T10 closed the session or no longer knew it
     */
    public boolean revoke(@Nullable String token) {
        if (token == null || token.isBlank()) return true;
        final httpCall.httpResponse response = send("POST", "logout", bearer(token), null);
        // 204; 401: T10 no longer knew it, so it is already closed
        return response.code() == 204 || response.code() == 401 || response.successful();
    }

    // =====================================================================
    // Orders pending at login (T10-rest 0.0.171)
    // =====================================================================

    /**
     * The rescue keys to note ({@link loginStep#keys()}). They are only valid once noted: as long as {@link
     * #keysNoted} is not called, the same ones come back at the next login.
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

    /** Tells T10 that the person has noted their rescue keys. */
    public result<Boolean> keysNoted(String pendingId) {
        final loginStep failure = failureOf("orders/keys/noted", post("orders/keys/noted", pending(pendingId)));
        return failure != null ? result.failure(reasonOf(failure)) : result.success(true);
    }

    /**
     * Retrieves the data export that is ready ({@code exportData} in {@link loginStep#offered()}).
     *
     * @param format {@code JSON}, or another format T10 offers
     * @return the content of the export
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
     * Confirms an erasure that is ready (an order of {@link loginStep#offered()} other than {@code exportData}). The
     * answer is {@link loginStep.Kind#ERASED}: the login stops there.
     */
    public loginStep erase(String pendingId, String order) {
        final JsonObject body = pending(pendingId);
        body.addProperty("order", order);
        body.addProperty("confirm", true);
        return read("orders/erase", post("orders/erase", body));
    }

    /** Withdraws a pending order (an erasure the person no longer wants). */
    public result<Boolean> withdraw(String pendingId, String order) {
        final JsonObject body = pending(pendingId);
        body.addProperty("order", order);
        final loginStep failure = failureOf("orders/withdraw", post("orders/withdraw", body));
        return failure != null ? result.failure(reasonOf(failure)) : result.success(true);
    }

    /** The orders have been gone through: T10 returns the next state ({@code OPEN} most often). */
    public loginStep ordersDone(String pendingId) {
        return read("orders/done", post("orders/done", pending(pendingId)));
    }

    // =====================================================================
    // Renewal without a password (T10-rest, t10r_ token)
    // =====================================================================

    /**
     * Reopens a session with the {@code t10r_} renewal token stored at login: without a password or a second factor.
     * The token is single-use; the {@code OPEN} answer stores the new session and the new renewal token. If the
     * account owes something, the answer is the arrival state ({@code ORDERS}, {@code BROWSER}), never a session. A
     * refusal by T10 about the token (copied, revoked, connections cut) erases it.
     *
     * <p>T10-rest 0.0.172: {@code POST session/renew} with the {@code renewToken} token alone (T10-rest 0.0.172,
     * refusal {@code RENEWAL_REFUSED}).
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
        // T10 spends the token as soon as it recognises it, whatever happens next (orders, browser step, code,
        // blocking, refusal): only an OPEN answer gives a new one, stored by read(). Presenting the old one again
        // would make it pass for a copy. A failure (5xx), a timeout or too many requests keep it for next time.
        if (answered(response)) session.renewalToken(null);
        return read("session/renew", response);
    }

    /**
     * {@link #renew()} in the words of {@link transport}: this is what it calls when a T10 session drops in the
     * middle of a call ({@link transport#restRenewal}). An arrival state (orders, browser, second factor) reopens
     * nothing without the person: the session stays closed, the application will send them back to the login screen.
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

    /**
     * T10 handled the request (2xx answer or 4xx refusal), as opposed to a passing failure that may have stopped it
     * before.
     */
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
    // Reading the answers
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
                // a login opened without a token would give no session: better to say so
                if (token == null || token.isBlank()) return unreadable(path, "état OPEN sans jeton");
                session.sessionToken(token);
                final String device = text(answer, "deviceToken");
                if (device != null) session.deviceToken(device);
                // the t10r_ renewal token, single-use: it replaces the previous one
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
            // a listener that fails does not change the answer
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
     * The refusal an answer carries, or {@code null} if the answer is a success. A T10 refusal is an {@code
     * application/problem+json} (RFC 9457) whose {@code code} is stable; it is brought back to the words of {@code
     * accounts.login} so that the application has only one vocabulary.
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
            // T10 no longer recognises this token: presenting it again would change nothing
            session.sessionToken(null);
        }
        // an expired code is not a failure of the person: the 10-minute code has to be started again
        if ("pendingExpired".equals(reason)) return loginStep.of(loginStep.Kind.EXPIRED);
        return loginStep.failed(reason);
    }

    /** The reason of a failure returned by {@link #failureOf}; an expired pending identifier has no reason of its own. */
    private static String reasonOf(loginStep failure) {
        return failure.failure() != null ? failure.failure() : "pendingExpired";
    }

    /** The reason, in the words of {@code accounts.login}, of a T10-rest problem code. */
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
            // the account owes T10 a step (REST session open but not authenticated yet)
            case "ARRIVAL_DUE" -> "arrivalRequired";
            case "ORDER_REFUSED" -> "orderRefused";
            case "KEYS_NOT_NOTED" -> "keysNotNoted";
            // the server is starting, is down or has failed: the application may try again later
            case "STARTING", "UNAVAILABLE", "SERVER_ERROR" -> "unavailable";
            // the renewal token is unknown, spent, copied (the lineage is then revoked) or cut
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
                // an unreadable interval counts as the default one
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
