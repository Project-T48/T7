package com.projectt48.T7.api;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.projectt48.T7.interfaces.httpCall;
import com.projectt48.T7.interfaces.sessionStorage;
import com.projectt48.T7.records.loginStep;
import com.projectt48.T7.records.loginStep.Kind;
import com.projectt48.T7.records.result;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * La connexion par T10-rest, lue contre les réponses que documente T10 ({@code 01-INTEGRATION.md}, « 7. REST »).
 * Le réseau est un faux qui garde les requêtes et rend des réponses écrites d'avance : rien ne sort du processus.
 */
public class restAccountsTest {

    private static final String BASE = "https://hif.example.com/";
    private static final String LOGIN = BASE + "t10/rest/v1/realms/HiF/login";

    private static final class Session implements sessionStorage {
        String token;
        String device;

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
    }

    private record Sent(String method, String url, Map<String, String> headers, String body) {
    }

    /** Un réseau qui rend ses réponses dans l'ordre et se souvient de ce qu'on lui a envoyé. */
    private static final class Fake implements httpCall {
        final List<Sent> sent = new ArrayList<>();
        final List<httpResponse> answers = new ArrayList<>();

        Fake answer(int code, String body) {
            answers.add(new httpResponse(code, body));
            return this;
        }

        Fake down() {
            answers.add(httpResponse.networkError());
            return this;
        }

        @Override
        public httpResponse post(String url, Map<String, String> headers, Map<String, String> form) {
            throw new AssertionError("T10-rest ne passe pas par le formulaire chiffré");
        }

        @Override
        public httpResponse request(String method, String url, Map<String, String> headers, String jsonBody) {
            sent.add(new Sent(method, url, Map.copyOf(headers), jsonBody));
            return answers.remove(0);
        }

        JsonObject body(int index) {
            return JsonParser.parseString(sent.get(index).body()).getAsJsonObject();
        }
    }

    private final Session session = new Session();
    private final Fake network = new Fake();
    private final restAccounts accounts = new restAccounts(BASE, "HiF", session, network);

    private static String problem(String code, int status) {
        return "{\"type\":\"urn:t10:problem:x\",\"title\":\"t\",\"status\":" + status + ",\"code\":\"" + code + "\"}";
    }

    // ---- la requête ----

    @Test
    public void loginPostsTheCredentialsAsJsonToTheRealm() {
        network.answer(200, "{\"state\":\"OPEN\",\"token\":\"t10s_abc\",\"idleSeconds\":1800}");
        accounts.login("a@b.fr", "secret");

        final Sent request = network.sent.get(0);
        assertEquals("POST", request.method());
        assertEquals(LOGIN, request.url());
        assertEquals("a@b.fr", network.body(0).get("email").getAsString());
        assertEquals("secret", network.body(0).get("password").getAsString());
        assertTrue(network.body(0).get("rememberDevice").getAsBoolean());
        // rien à présenter avant d'avoir une session
        assertFalse(request.headers().containsKey("Authorization"));
        assertFalse(network.body(0).has("deviceToken"));
        assertFalse(network.body(0).has("pendingId"));
    }

    @Test
    public void aKnownDeviceIsPresented() {
        session.device = "dev-1";
        network.answer(200, "{\"state\":\"OPEN\",\"token\":\"t10s_abc\"}");
        accounts.login("a@b.fr", "secret");
        assertEquals("dev-1", network.body(0).get("deviceToken").getAsString());
    }

    @Test
    public void continuingALoginCarriesThePendingId() {
        network.answer(200, "{\"state\":\"OPEN\",\"token\":\"t10s_abc\"}");
        accounts.login("a@b.fr", "secret", "pend-9");
        assertEquals("pend-9", network.body(0).get("pendingId").getAsString());
    }

    @Test
    public void aRealmIdCannotInjectAPath() {
        for (String bad : new String[]{null, "", "a/b", "a b", "../x", "a?b"}) {
            assertThrows(String.valueOf(bad), IllegalArgumentException.class,
                    () -> new restAccounts(BASE, bad, session, network));
        }
    }

    @Test
    public void anAddressInTheClearIsRefused() {
        // le mot de passe part en clair dans le corps : TLS est tout ce qui le protège
        assertThrows(IllegalArgumentException.class,
                () -> new restAccounts("http://hif.example.com/", "HiF", session, network));
    }

    // ---- les états ----

    @Test
    public void anOpenSessionStoresTheTokenAndTheDevice() {
        network.answer(200, "{\"state\":\"OPEN\",\"token\":\"t10s_abc\",\"tokenType\":\"Bearer\","
                + "\"idleSeconds\":1800,\"deviceToken\":\"dev-2\"}");
        final loginStep step = accounts.login("a@b.fr", "secret");

        assertEquals(Kind.OPEN, step.kind());
        assertTrue(step.open());
        assertEquals("t10s_abc", session.token);
        assertEquals("dev-2", session.device);
    }

    @Test
    public void anOpenAnswerWithoutATokenIsUnreadableAndStoresNothing() {
        network.answer(200, "{\"state\":\"OPEN\"}");
        final loginStep step = accounts.login("a@b.fr", "secret");

        assertEquals(Kind.FAILED, step.kind());
        assertEquals("unreadable", step.failure());
        assertNull(session.token);
    }

    @Test
    public void aSecondFactorIsAskedWithThePendingId() {
        network.answer(200, "{\"state\":\"OTP_REQUIRED\",\"pendingId\":\"pend-1\"}");
        final loginStep step = accounts.login("a@b.fr", "secret");

        assertEquals(Kind.OTP_REQUIRED, step.kind());
        assertEquals("pend-1", step.pendingId());
        assertNull(session.token);
    }

    @Test
    public void theOtpCodeGoesWithThePendingId() {
        network.answer(200, "{\"state\":\"OPEN\",\"token\":\"t10s_abc\"}");
        final loginStep step = accounts.verifyOtp("pend-1", "123456");

        assertEquals(LOGIN + "/otp", network.sent.get(0).url());
        assertEquals("pend-1", network.body(0).get("pendingId").getAsString());
        assertEquals("123456", network.body(0).get("code").getAsString());
        assertTrue(step.open());
    }

    @Test
    public void aBrowserStepGivesTheCodeTheAddressAndThePollId() {
        network.answer(200, "{\"state\":\"BROWSER\",\"pendingId\":\"pend-2\",\"pollId\":\"poll-1\","
                + "\"code\":\"ABCDE12345FGHIJ\",\"verificationUri\":\"https://hif.example.com/t10-code\","
                + "\"verificationUriComplete\":\"https://hif.example.com/t10-code?code=ABCDE12345FGHIJ\","
                + "\"interval\":3}");
        final loginStep step = accounts.login("a@b.fr", "secret");

        assertEquals(Kind.BROWSER, step.kind());
        assertEquals("pend-2", step.pendingId());
        assertEquals("poll-1", step.pollId());
        assertEquals("ABCDE12345FGHIJ", step.code());
        assertEquals("https://hif.example.com/t10-code", step.verificationUri());
        assertEquals("https://hif.example.com/t10-code?code=ABCDE12345FGHIJ", step.verificationUriComplete());
        assertEquals(3, step.intervalSeconds());
        assertNull(session.token);
    }

    @Test
    public void aMissingIntervalIsTheDefaultOne() {
        network.answer(200, "{\"state\":\"BROWSER\",\"pollId\":\"p\",\"code\":\"C\"}");
        assertEquals(loginStep.DEFAULT_INTERVAL_SECONDS, accounts.login("a@b.fr", "secret").intervalSeconds());
    }

    @Test
    public void pollingWalksPendingSlowDownContinueOpen() {
        network.answer(200, "{\"state\":\"PENDING\",\"interval\":5}")
                .answer(200, "{\"state\":\"SLOW_DOWN\",\"interval\":10}")
                .answer(200, "{\"state\":\"CONTINUE\",\"pendingId\":\"pend-2\"}")
                .answer(200, "{\"state\":\"OPEN\",\"token\":\"t10s_abc\"}");

        assertEquals(Kind.PENDING, accounts.poll("poll-1").kind());
        final loginStep slow = accounts.poll("poll-1");
        assertEquals(Kind.SLOW_DOWN, slow.kind());
        assertEquals(10, slow.intervalSeconds());
        final loginStep cont = accounts.poll("poll-1");
        assertEquals(Kind.CONTINUE, cont.kind());
        assertEquals("pend-2", cont.pendingId());
        assertEquals(Kind.OPEN, accounts.poll("poll-1").kind());

        assertEquals(LOGIN.replace("login", "handoff/poll"), network.sent.get(0).url());
        assertEquals("poll-1", network.body(0).get("pollId").getAsString());
        assertEquals("t10s_abc", session.token);
    }

    @Test
    public void anExpiredCodeSaysToStartAgain() {
        network.answer(200, "{\"state\":\"EXPIRED\"}").answer(410, problem("PENDING_EXPIRED", 410));
        assertEquals(Kind.EXPIRED, accounts.poll("poll-1").kind());
        assertEquals(Kind.EXPIRED, accounts.poll("poll-1").kind());
    }

    @Test
    public void anUnknownStateIsUnreadable() {
        network.answer(200, "{\"state\":\"SOMETHING_NEW\"}").answer(200, "[]").answer(200, "not json");
        for (int i = 0; i < 3; i++) {
            final loginStep step = accounts.login("a@b.fr", "secret");
            assertEquals(Kind.FAILED, step.kind());
            assertEquals("unreadable", step.failure());
        }
    }

    // ---- les refus ----

    @Test
    public void refusalsAreReadInTheWordsOfTheLegacyLogin() {
        final String[][] cases = {
                {"INVALID_CREDENTIALS", "401", "invalid"},
                {"TOO_MANY_ATTEMPTS", "429", "locked"},
                {"ACCOUNT_BLOCKED", "403", "blocked"},
                {"AWAITING_VALIDATION", "403", "awaitingValidation"},
                {"LOGIN_DISABLED", "403", "loginDisabled"},
                {"LINK_REQUIRED", "403", "linkRequired"},
                {"PASSWORD_EXPIRED", "403", "passwordExpired"},
                {"REGISTRATION_INCOMPLETE", "403", "registrationIncomplete"},
                {"BROWSER_STEP_UNAVAILABLE", "403", "browserStepUnavailable"},
                {"REALM_NOT_FOUND", "404", "realmNotFound"},
                {"STARTING", "503", "unavailable"},
                {"UNAVAILABLE", "503", "unavailable"},
                {"SERVER_ERROR", "500", "unavailable"},
        };
        for (String[] c : cases) {
            network.answer(Integer.parseInt(c[1]), problem(c[0], Integer.parseInt(c[1])));
            final loginStep step = accounts.login("a@b.fr", "secret");
            assertEquals(c[0], Kind.FAILED, step.kind());
            assertEquals(c[0], c[2], step.failure());
        }
        assertNull(session.token);
    }

    @Test
    public void aRefusalWithoutAProblemBodyKeepsItsStatus() {
        network.answer(502, "<html>bad gateway</html>");
        assertEquals("http-502", accounts.login("a@b.fr", "secret").failure());
    }

    @Test
    public void aLostNetworkIsReportedAsSuch() {
        network.down();
        final loginStep step = accounts.login("a@b.fr", "secret");
        assertEquals(Kind.FAILED, step.kind());
        assertEquals("network", step.failure());
    }

    @Test
    public void aRefusedSessionClearsTheStoredToken() {
        session.token = "t10s_old";
        network.answer(401, problem("INVALID_TOKEN", 401));
        final result<String> answer = accounts.session();

        assertFalse(answer.successful());
        assertEquals("session", answer.reason());
        assertNull(session.token);
    }

    // ---- la session ----

    @Test
    public void sessionAsksT10WithTheBearerAndReadsTheUser() {
        session.token = "t10s_abc";
        network.answer(200, "{\"realmId\":\"HiF\",\"idUser\":\"u-7\",\"idleSeconds\":1800}");
        final result<String> answer = accounts.session();

        assertTrue(answer.successful());
        assertEquals("u-7", answer.value());
        final Sent request = network.sent.get(0);
        assertEquals("GET", request.method());
        assertEquals(BASE + "t10/rest/v1/realms/HiF/session", request.url());
        assertEquals("Bearer t10s_abc", request.headers().get("Authorization"));
        assertNull(request.body());
    }

    @Test
    public void sessionWithoutATokenDoesNotCallT10() {
        final result<String> answer = accounts.session();
        assertEquals("session", answer.reason());
        assertTrue(network.sent.isEmpty());
    }

    @Test
    public void logoutClearsTheTokenEvenWhenTheNetworkIsDown() {
        session.token = "t10s_abc";
        session.device = "dev-1";
        network.down();

        assertFalse(accounts.logout());
        assertNull(session.token);
        // le jeton d'appareil survit à la déconnexion
        assertEquals("dev-1", session.device);
        assertEquals("Bearer t10s_abc", network.sent.get(0).headers().get("Authorization"));
        assertEquals(BASE + "t10/rest/v1/realms/HiF/logout", network.sent.get(0).url());
    }

    @Test
    public void logoutIsConfirmedByT10OrByItsIgnoranceOfTheSession() {
        session.token = "t10s_abc";
        network.answer(204, null);
        assertTrue(accounts.logout());

        session.token = "t10s_abc";
        network.answer(401, problem("INVALID_TOKEN", 401));
        assertTrue(accounts.logout());
    }

    @Test
    public void logoutWithoutASessionSendsNothing() {
        assertTrue(accounts.logout());
        assertTrue(network.sent.isEmpty());
    }

    @Test
    public void aHostWithoutJsonSupportSaysSo() {
        final httpCall oldHost = (url, headers, form) -> httpCall.httpResponse.networkError();
        assertThrows(UnsupportedOperationException.class, () -> oldHost.request("GET", BASE, Map.of(), null));
    }
}
