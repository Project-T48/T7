/*
 *
 */
package com.projectt48.T7.api;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.projectt48.T6.enums.enumRefReturnDelete;
import com.projectt48.T7.internal.net.httpCall;
import com.projectt48.T7.interfaces.sessionStorage;
import com.projectt48.T7.internal.net.transport;
import com.projectt48.T7.records.result;
import com.projectt48.T7.records.serverResponse;

import org.junit.Test;

import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

/**
 * {@code messages.delete} and {@code groups.delete}: the request they build and how they read the
 * answer. The network is a fake and nothing leaves the process. The payload encryption is not
 * exercised here (the vector library hands back nothing under the unit-test runner), so the answer
 * is classified from an already opened {@link serverResponse}, which is what the transport hands to
 * these methods; the request is checked by its address, header and parameter names.
 */
public class deleteCallsTest {

    private static final class Session implements sessionStorage {
        String token = "tok";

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
            return null;
        }

        @Override
        public void deviceToken(String token) {
        }
    }

    /** A fake network that remembers the request and answers with {@code code} and {@code body}. */
    private static final class Fake implements httpCall {
        final AtomicReference<String> url = new AtomicReference<>();
        final AtomicReference<Map<String, String>> form = new AtomicReference<>();
        final AtomicReference<Map<String, String>> headers = new AtomicReference<>();
        final int code;
        final String body;

        Fake(int code, String body) {
            this.code = code;
            this.body = body;
        }

        @Override
        public httpResponse post(String url, Map<String, String> headers, Map<String, String> form) {
            this.url.set(url);
            this.headers.set(headers);
            this.form.set(form);
            return new httpResponse(code, body);
        }
    }

    /** What the transport hands over once it has opened the envelope of a successful state. */
    private static serverResponse opened(String code) {
        final String codeReturn = code == null ? "" : ",\"Code_Return\":[{\"reussite\":\"" + code + "\"}]";
        return serverResponse.success("{\"StateRequest\":[{\"error\":\"\",\"state\":1}]" + codeReturn + "}");
    }

    private static transport over(Fake network) {
        return new transport("https://hif.example.com", new Session(), network);
    }

    @Test
    public void deletingAMessageCallsTheRouteWithTheGroupAndTheMessageOnly() {
        final Fake network = new Fake(200, null);
        new messages(over(network)).delete("g1", "m1");

        assertEquals("https://hif.example.com/deleteMessage", network.url.get());
        assertEquals("tok", network.headers.get().get("token"));
        // never the author: the server reads it from the session
        assertEquals(java.util.Set.of("idGroup", "idMessage"), network.form.get().keySet());
    }

    @Test
    public void deletingAGroupCallsTheRouteWithTheGroupOnly() {
        final Fake network = new Fake(200, null);
        new groups(over(network)).delete("g1");

        assertEquals("https://hif.example.com/deleteGroup", network.url.get());
        assertEquals("tok", network.headers.get().get("token"));
        assertEquals(java.util.Set.of("idGroup"), network.form.get().keySet());
    }

    @Test
    public void okAndNotFoundAreSuccessfulAnswersWithTheirOwnMeaning() {
        final result<enumRefReturnDelete> ok = messages.deleteCode(opened("ok"));
        assertTrue(ok.successful());
        assertEquals(enumRefReturnDelete.ok, ok.value());

        final result<enumRefReturnDelete> notFound = messages.deleteCode(opened("notFound"));
        assertTrue(notFound.successful());
        assertEquals(enumRefReturnDelete.notFound, notFound.value());
    }

    @Test
    public void aRefusedStateKeepsTheServersReason() {
        for (String reason : new String[]{"var", "connexion", "sql"}) {
            final result<enumRefReturnDelete> outcome = messages.deleteCode(serverResponse.failure(reason));
            assertFalse(outcome.successful());
            assertNull(outcome.value());
            assertEquals(reason, outcome.reason());
        }
    }

    @Test
    public void aCodeThatIsNotInTheEnumIsUnreadableNotASuccess() {
        for (String code : new String[]{"deleted", "OK", ""}) {
            final result<enumRefReturnDelete> outcome = messages.deleteCode(opened(code));
            assertFalse(code, outcome.successful());
            assertEquals(serverResponse.REASON_UNREADABLE, outcome.reason());
        }
    }

    @Test
    public void aSuccessfulStateWithoutACodeIsUnreadable() {
        assertEquals(serverResponse.REASON_UNREADABLE, messages.deleteCode(opened(null)).reason());
        assertEquals(serverResponse.REASON_UNREADABLE, messages.deleteCode(serverResponse.success(null)).reason());
    }

    @Test
    public void tooManyDeletionsIsAnHttpFailureTheCallerCanRecognise() {
        final result<enumRefReturnDelete> outcome = new messages(over(new Fake(429, null))).delete("g1", "m1");
        assertFalse(outcome.successful());
        assertEquals("http-429", outcome.reason());
    }

    @Test
    public void aCallSlowedByTheDoorOfHifIsBusy() {
        // HiF beta-119 counts every call of an account: 429 whose body is « busy » (DEFENSE.md §7)
        final result<enumRefReturnDelete> outcome = new messages(over(new Fake(429, "busy"))).delete("g1", "m1");
        assertFalse(outcome.successful());
        assertEquals(serverResponse.REASON_BUSY, outcome.reason());
    }

    @Test
    public void aForbiddenCallIsAnHttpFailure() {
        final result<enumRefReturnDelete> outcome = new groups(over(new Fake(403, null))).delete("g1");
        assertEquals("http-403", outcome.reason());
    }

    @Test
    public void aMissingSessionAnswerClearsTheTokenAndSaysSession() {
        final Session session = new Session();
        final transport transport = new transport("https://hif.example.com", session, new Fake(401, null));
        final result<enumRefReturnDelete> outcome = new messages(transport).delete("g1", "m1");
        assertEquals(serverResponse.REASON_SESSION, outcome.reason());
        assertNull(session.token);
    }

    @Test
    public void noNetworkIsReportedAsNetwork() {
        final result<enumRefReturnDelete> outcome = new groups(over(new Fake(0, null))).delete("g1");
        assertEquals(serverResponse.REASON_NETWORK, outcome.reason());
    }
}
