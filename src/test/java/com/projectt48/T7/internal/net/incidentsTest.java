package com.projectt48.T7.internal.net;

import com.projectt48.T7.internal.net.httpCall;
import com.projectt48.T7.interfaces.sessionStorage;
import com.projectt48.T7.records.serverResponse;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/** Les incidents techniques : un motif précis pour l'appelant, le détail pour l'écouteur. */
public class incidentsTest {

    private static final class Session implements sessionStorage {
        public String sessionToken() { return null; }
        public void sessionToken(String token) { }
        public String deviceToken() { return null; }
        public void deviceToken(String token) { }
    }

    private static httpCall answering(int code, String body) {
        return (url, headers, form) -> new httpCall.httpResponse(code, body);
    }

    private final List<String> seen = new ArrayList<>();

    private transport transport(httpCall network, java.util.function.UnaryOperator<String> decrypt) {
        final transport transport = new transport("https://hif.example.com/", new Session(), network, value -> value, decrypt);
        transport.incidents((path, reason, detail) -> seen.add(path + "|" + reason + "|" + detail));
        return transport;
    }

    @Test
    public void anUndecryptableAnswerSaysWhy() {
        final serverResponse response = transport(answering(200, "{}"), body -> {
            throw new IllegalStateException("Échec du déchiffrement", new RuntimeException("Paramètres de chiffrement absents."));
        }).call("selectVersion", Map.of());
        assertEquals(serverResponse.REASON_UNDECRYPTABLE, response.reason());
        assertEquals(1, seen.size());
        assertTrue(seen.get(0), seen.get(0).startsWith("selectVersion|undecryptable|IllegalStateException: Échec du déchiffrement"));
        assertTrue(seen.get(0), seen.get(0).contains("Paramètres de chiffrement absents."));
    }

    @Test
    public void anAnswerWithoutTheEnvelopeIsMalformed() {
        assertEquals(serverResponse.REASON_MALFORMED, transport(answering(200, "{\"other\":1}"), body -> body)
                .call("selectNews", Map.of()).reason());
        assertEquals(serverResponse.REASON_MALFORMED, transport(answering(200, "<html>proxy</html>"), body -> body)
                .call("selectNews", Map.of()).reason());
        assertEquals(2, seen.size());
        assertTrue(seen.get(0), seen.get(0).startsWith("selectNews|malformed|pas d'objet T8_value"));
    }

    @Test
    public void anHttpErrorAndAnOrdinaryRefusalAreTold() {
        assertEquals("http-502", transport(answering(502, null), body -> body).call("selectNews", Map.of()).reason());
        assertEquals("selectNews|http-502|réponse vide", seen.get(0));

        final String refused = "{\"T8_value\":{\"StateRequest\":[{\"state\":0,\"error\":\"var\"}]}}";
        assertEquals("var", transport(answering(200, refused), body -> body).call("insertGroup", Map.of()).reason());
        assertEquals("an ordinary refusal is not an incident", 1, seen.size());
    }

    @Test
    public void aLostSessionSaysHiFsReasonAndHowTheRenewalWent() {
        // no renewal token in this session: the 401 is final
        assertEquals(serverResponse.REASON_SESSION, transport(answering(401, "SESSION_EXPIRED"), body -> body)
                .call("selectUserProfile", Map.of()).reason());
        assertEquals(1, seen.size());
        assertTrue(seen.get(0), seen.get(0).startsWith(
                "selectUserProfile|session|HTTP 401 de HiF (SESSION_EXPIRED), aucun renouvellement possible"));
    }

    @Test
    public void anErrorPageInsteadOfAReasonIsNotRepeated() {
        transport(answering(401, "<html><body>401</body></html>"), body -> body).call("selectGroups", Map.of());
        assertTrue(seen.get(0), seen.get(0).startsWith("selectGroups|session|HTTP 401 de HiF (motif non dit)"));
    }

    @Test
    public void aServletAnsweringSessionIsAnIncident() {
        final String lost = "{\"T8_value\":{\"StateRequest\":[{\"state\":0,\"error\":\"session\"}]}}";
        assertEquals("session", transport(answering(200, lost), body -> body)
                .call("selectUserProfile", Map.of()).reason());
        assertEquals(List.of("selectUserProfile|session|réponse de HiF : la servlet n'a trouvé aucune session vérifiée"),
                seen);
    }

    @Test
    public void aFailingListenerDoesNotChangeTheAnswer() {
        final transport transport = new transport("https://hif.example.com/", new Session(), answering(200, "{}"),
                value -> value, body -> { throw new IllegalStateException("x"); });
        transport.incidents((path, reason, detail) -> { throw new IllegalStateException("listener"); });
        assertEquals(serverResponse.REASON_UNDECRYPTABLE, transport.call("selectVersion", Map.of()).reason());
    }
}
