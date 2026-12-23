package com.projectt48.T7.internal.net;

import com.projectt48.T7.startup.Startup;
import org.junit.Test;

import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** The exclusion of an account as HiF 2.0.0-beta-144 says it: a call refused, a stream closed, and the end told. */
public class ExclusionWatchTest {

    private long now = 1_000;
    private final ExclusionWatch watch = new ExclusionWatch(() -> now);
    private httpCall.httpResponse answer = new httpCall.httpResponse(200, "{}");

    private final httpCall wrapped = watch.watch(new httpCall() {
        @Override
        public httpResponse post(String url, Map<String, String> headers, Map<String, String> form) {
            return answer;
        }

        @Override
        public httpResponse request(String method, String url, Map<String, String> headers, String jsonBody) {
            return answer;
        }
    });

    @Test
    public void aRefusedCallTellsTheEndWhichPassesByItself() {
        wrapped.post("https://h/x", Map.of(), Map.of());
        assertEquals(0, watch.until());

        answer = new httpCall.httpResponse(403, "{\"error\":\"excluded\",\"until\":5000}");
        assertEquals("the answer goes on to the caller", 403, wrapped.post("https://h/x", Map.of(), Map.of()).code());
        assertEquals(5000, watch.until());

        now = 5000;
        assertEquals(0, watch.until());
    }

    @Test
    public void anotherAccountThatEntersIsNotTheOneExcluded() {
        watch.streamClosed(4403, "excluded:9000");
        wrapped.post("https://h/selectVersion", Map.of(), Map.of());
        assertEquals("a call open to everyone says nothing", 9000, watch.until());
        wrapped.post("https://h/selectUserProfile", Map.of(), Map.of());
        assertEquals(0, watch.until());
    }

    @Test
    public void aClosedStreamTellsItToo() {
        watch.streamClosed(1013, "maintenance");
        assertEquals(0, watch.until());
        watch.streamClosed(4403, "excluded:9000");
        assertEquals(9000, watch.until());
    }

    @Test
    public void onlyHiFsWordIsAnExclusion() {
        assertEquals(-1, ExclusionWatch.refused(403, "<html>Forbidden</html>"));
        assertEquals(-1, ExclusionWatch.refused(403, "{\"error\":\"other\"}"));
        assertEquals(-1, ExclusionWatch.refused(200, "{\"error\":\"excluded\"}"));
        assertEquals(0, ExclusionWatch.refused(403, "{\"error\":\"excluded\"}"));
        assertEquals(-1, ExclusionWatch.closed(1008, "excluded:1"));
        assertEquals(0, ExclusionWatch.closed(4403, "excluded"));
    }

    @Test
    public void theLoginIsWhatToOffer() {
        assertTrue(Startup.sessionLost("excluded"));
        assertTrue(Startup.sessionLost("session"));
        assertFalse(Startup.sessionLost("network"));
    }
}
