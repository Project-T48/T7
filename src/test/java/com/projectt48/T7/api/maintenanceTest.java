package com.projectt48.T7.api;

import com.projectt48.T7.internal.net.httpCall;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** The maintenance of HiF as T7 sees it: from the answers and from the closing of the stream. */
public class maintenanceTest {

    private static final String MAINTENANCE = "{\"error\":\"maintenance\",\"retryAfter\":42}";

    private final maintenance watched = new maintenance();
    private final List<String> told = new ArrayList<>();

    public maintenanceTest() {
        watched.listener((active, retryAfter) -> told.add(active + "/" + retryAfter));
    }

    @Test
    public void aMaintenanceAnswerStartsItOnceAndAnOrdinaryAnswerEndsIt() {
        watched.seen(new httpCall.httpResponse(503, MAINTENANCE));
        watched.seen(new httpCall.httpResponse(503, MAINTENANCE));
        assertTrue(watched.active());
        assertEquals(42, watched.retryAfterSeconds());

        watched.seen(new httpCall.httpResponse(200, "{}"));
        assertFalse(watched.active());
        assertEquals(0, watched.retryAfterSeconds());
        assertEquals(List.of("true/42", "false/0"), told);
    }

    @Test
    public void aNetworkFailureSaysNothingAboutTheServer() {
        watched.seen(new httpCall.httpResponse(503, MAINTENANCE));
        watched.seen(httpCall.httpResponse.networkError());
        assertTrue(watched.active());
        assertEquals(List.of("true/42"), told);
    }

    @Test
    public void anotherRefusalIsNotAMaintenance() {
        watched.seen(new httpCall.httpResponse(503, "<html>proxy down</html>"));
        watched.seen(new httpCall.httpResponse(503, "{\"error\":\"rights_unavailable\"}"));
        watched.seen(new httpCall.httpResponse(500, null));
        assertFalse(watched.active());
        assertTrue(told.isEmpty());
        assertEquals(0, maintenance.maintenanceRetryAfter("{\"error\":\"maintenance\"}"));
    }

    @Test
    public void theStreamClosedForMaintenanceStartsItAndItsOpeningEndsIt() {
        watched.streamClosed(1013, "sessionRenewed");
        watched.streamClosed(1006, null);
        assertFalse(watched.active());

        watched.streamClosed(1013, maintenance.REASON);
        assertTrue(watched.active());
        watched.streamOpened();
        assertFalse(watched.active());
        assertEquals(List.of("true/0", "false/0"), told);
    }

    @Test
    public void theWatchedTransportPassesEveryAnswerThrough() {
        final httpCall network = new httpCall() {
            @Override
            public httpResponse post(String url, Map<String, String> headers, Map<String, String> form) {
                return new httpResponse(503, MAINTENANCE);
            }

            @Override
            public httpResponse request(String method, String url, Map<String, String> headers, String jsonBody) {
                return new httpResponse(200, "{}");
            }
        };
        final httpCall wrapped = watched.watch(network);

        assertEquals(503, wrapped.post("https://h/x", Map.of(), Map.of()).code());
        assertTrue(watched.active());
        assertEquals(200, wrapped.request("GET", "https://h/session", Map.of(), null).code());
        assertFalse(watched.active());
    }
    @Test
    public void theEndToldByTheAdministrationIsKeptWhileItLasts() {
        watched.seen(new httpCall.httpResponse(503,
                "{\"error\":\"maintenance\",\"retryAfter\":60,\"until\":1800000000000}"));
        assertEquals(1_800_000_000_000L, watched.until());
        assertEquals("closing the stream keeps what the last answer said", 1_800_000_000_000L,
                stillUntilAfterClosing());
        watched.streamOpened();
        assertEquals(0, watched.until());
        assertEquals(0, maintenance.maintenanceUntil(MAINTENANCE));
        assertEquals(0, maintenance.maintenanceUntil("{\"error\":\"other\",\"until\":5}"));
    }

    private long stillUntilAfterClosing() {
        watched.streamClosed(1013, maintenance.REASON);
        return watched.until();
    }
}
