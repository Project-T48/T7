package com.projectt48.T7.api;

import com.projectt48.T7.internal.net.httpCall;
import org.junit.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/** The minimum version of T8 as T7 sees it: the version sent on every call, the refusal of HiF told once. */
public class obsoleteTest {

    private static final String REFUSED = "{\"error\":\"obsolete\",\"minimum\":70}";

    private final obsolete watched = new obsolete();
    private final List<Integer> told = new ArrayList<>();

    public obsoleteTest() {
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
    public void theVersionGoesWithEveryCallOnceKnown() {
        final Network network = new Network();
        final httpCall wrapped = watched.watch(network);

        wrapped.request("GET", "https://h/session", Map.of("Authorization", "x"), null);
        assertNull("no version given: nothing sent", network.headers.get(obsolete.HEADER));

        watched.clientVersion(68);
        final Map<String, String> given = new HashMap<>(Map.of("Authorization", "x"));
        wrapped.post("https://h/login", given, Map.of());
        assertEquals("68", network.headers.get(obsolete.HEADER));
        assertEquals("x", network.headers.get("Authorization"));
        assertFalse("the caller's headers are left alone", given.containsKey(obsolete.HEADER));

        wrapped.request("GET", "https://h/session", null, null);
        assertEquals("68", network.headers.get(obsolete.HEADER));
    }

    @Test
    public void aRefusedCallIsToldOnceWithTheMinimum() {
        final Network network = new Network();
        network.answer = new httpCall.httpResponse(426, REFUSED);
        final httpCall wrapped = watched.watch(network);

        assertEquals(426, wrapped.request("GET", "https://h/x", Map.of(), null).code());
        wrapped.post("https://h/y", Map.of(), Map.of());
        assertTrue(watched.refused());
        assertEquals(70, watched.minimum());
        assertEquals(List.of(70), told);
    }

    @Test
    public void anotherAnswerIsNotARefusal() {
        watched.seen(new httpCall.httpResponse(426, "<html>upgrade</html>"));
        watched.seen(new httpCall.httpResponse(503, "{\"error\":\"maintenance\"}"));
        watched.seen(new httpCall.httpResponse(200, REFUSED));
        watched.seen(httpCall.httpResponse.networkError());
        assertFalse(watched.refused());
        assertTrue(told.isEmpty());
        assertEquals(0, obsolete.minimumOf("{\"error\":\"obsolete\"}"));
        assertEquals(-1, obsolete.minimumOf("[]"));
    }

    @Test
    public void theStreamClosedForTheVersionIsFinal() {
        assertTrue(obsolete.refusedStream(4426, "obsolete"));
        assertFalse(obsolete.refusedStream(4426, "other"));
        assertFalse(obsolete.refusedStream(1013, "obsolete"));

        watched.streamClosed(1013, maintenance.REASON);
        assertFalse(watched.refused());
        watched.streamClosed(obsolete.CLOSE_CODE, obsolete.REASON);
        assertTrue(watched.refused());
        assertEquals("the closing does not say the minimum", List.of(0), told);
    }

    @Test
    public void aListenerThatThrowsDoesNotBreakTheCall() {
        watched.listener(minimum -> {
            throw new IllegalStateException("host bug");
        });
        assertEquals(426, watched.seen(new httpCall.httpResponse(426, REFUSED)).code());
        assertTrue(watched.refused());
    }
}
