package com.projectt48.T7.api;

import com.projectt48.T6.enums.enumRefReturnDelete;
import com.projectt48.T7.internal.net.httpCall;
import com.projectt48.T7.interfaces.streamListener;
import com.projectt48.T7.internal.net.wsConnection;
import com.projectt48.T7.internal.net.fakeServer;
import com.projectt48.T7.internal.net.transport;
import com.projectt48.T7.records.result;
import com.projectt48.T7.records.serverResponse;
import org.junit.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/** The server meant, as T7 sees it: its address sent on every call and on the stream, another server told once. */
public class originTest {

    private static final String REFUSED = "{\"error\":\"wrongServer\",\"origin\":\"https://other.example.org\"}";

    private final origin watched = new origin();
    private final List<String> told = new ArrayList<>();

    public originTest() {
        watched.listener(told::add);
    }

    /** A transport that keeps the headers it was given and answers what the test wants. */
    private static final class Network implements httpCall {
        Map<String, String> headers;
        httpResponse answer = new httpResponse(200, "{}");

        @Override
        public httpResponse post(String url, Map<String, String> headers, Map<String, String> form) {
            this.headers = headers;
            return answer;
        }

        @Override
        public httpResponse request(String method, String url, Map<String, String> headers, String jsonBody) {
            this.headers = headers;
            return answer;
        }
    }

    @Test
    public void oneAddressHoweverItIsWritten() {
        assertEquals("https://hif.example.org", origin.canonical(" HTTPS://HiF.Example.org:443// "));
        assertEquals("https://hif.example.org:8443", origin.canonical("https://hif.example.org:8443/"));
        assertTrue(origin.same("https://hif.example.org/", "https://HIF.example.org:443"));
        assertFalse(origin.same("https://hif.example.org:8443", "https://hif.example.org"));
        assertFalse(origin.same(null, "https://hif.example.org"));
    }

    @Test
    public void theAddressGoesWithEveryCallOnceKnown() {
        final Network network = new Network();
        final httpCall wrapped = watched.watch(network);

        wrapped.request("GET", "https://h/session", Map.of("Authorization", "x"), null);
        assertNull("no address given: nothing sent", network.headers.get(origin.HEADER));

        watched.expect("https://HiF.example.org/");
        final Map<String, String> given = new HashMap<>(Map.of("Authorization", "x"));
        wrapped.post("https://h/login", given, Map.of());
        assertEquals("https://hif.example.org", network.headers.get(origin.HEADER));
        assertEquals("x", network.headers.get("Authorization"));
        assertFalse("the caller's headers are left alone", given.containsKey(origin.HEADER));

        watched.expect(" ");
        wrapped.request("GET", "https://h/session", null, null);
        assertNull(network.headers);
    }

    @Test
    public void anotherServerIsToldOnceWithItsAddress() {
        final Network network = new Network();
        network.answer = new httpCall.httpResponse(421, REFUSED);
        watched.expect("https://hif.example.org");
        final httpCall wrapped = watched.watch(network);

        assertEquals(421, wrapped.request("GET", "https://h/x", Map.of(), null).code());
        wrapped.post("https://h/y", Map.of(), Map.of());
        assertTrue(watched.refused());
        assertEquals("https://other.example.org", watched.answeredBy());
        assertEquals(List.of("https://other.example.org"), told);
    }

    @Test
    public void anotherAnswerIsNotARefusal() {
        watched.seen(new httpCall.httpResponse(421, "<html>misdirected</html>"));
        watched.seen(new httpCall.httpResponse(426, "{\"error\":\"obsolete\"}"));
        watched.seen(new httpCall.httpResponse(200, REFUSED));
        watched.seen(httpCall.httpResponse.networkError());
        assertFalse(watched.refused());
        assertTrue(told.isEmpty());
        assertEquals("", origin.answeredByOf("{\"error\":\"wrongServer\"}"));
        assertNull(origin.answeredByOf("[]"));
    }

    @Test
    public void aCallRefusedByAnotherServerFailsAsWrongServer() {
        final Network network = new Network();
        network.answer = new httpCall.httpResponse(421, REFUSED);
        watched.expect("https://hif.example.org");
        final transport transport = new transport("https://hif.example.org", new fakeServer.memory("tok", null),
                watched.watch(network));

        final result<enumRefReturnDelete> outcome = new groups(transport).delete("g1");

        assertEquals(serverResponse.REASON_WRONG_SERVER, outcome.reason());
        assertEquals("https://hif.example.org", network.headers.get(origin.HEADER));
        assertEquals(List.of("https://other.example.org"), told);
    }

    @Test
    public void theStreamCarriesTheAddressAndARefusedHandshakeIsTold() {
        final List<Map<String, String>> handshakes = new ArrayList<>();
        final List<wsConnection.listener> listeners = new ArrayList<>();
        final wsConnection network = (url, headers, listener) -> {
            handshakes.add(Map.copyOf(headers));
            listeners.add(listener);
            return new wsConnection.session() {
                @Override
                public boolean send(String message) {
                    return false;
                }

                @Override
                public void close(int code, String reason) {
                }

                @Override
                public boolean isOpen() {
                    return false;
                }
            };
        };
        final fakeServer.memory session = new fakeServer.memory("tok", "r1");
        final stream stream = new stream("wss://hif.example.org/", session, network, new fakeServer().transport(session));
        stream.origin(watched);
        watched.expect("https://hif.example.org/");
        final List<String> events = new ArrayList<>();

        stream.connect("u1", "d1", "1", new streamListener() {
            @Override
            public void onError(Throwable cause) {
                events.add("error");
            }
        });
        listeners.get(0).onError(new wsConnection.refused(421));

        assertEquals("https://hif.example.org", handshakes.get(0).get(origin.HEADER));
        assertTrue(watched.refused());
        assertEquals(List.of(""), told);
        assertEquals(List.of("error"), events);
    }

    @Test
    public void aListenerThatThrowsDoesNotBreakTheCall() {
        watched.listener(address -> {
            throw new IllegalStateException("host bug");
        });
        assertEquals(421, watched.seen(new httpCall.httpResponse(421, REFUSED)).code());
        assertTrue(watched.refused());
    }
}
