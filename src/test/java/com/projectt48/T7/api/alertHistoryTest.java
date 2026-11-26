/*
 *
 */
package com.projectt48.T7.api;

import com.google.gson.Gson;
import com.projectt48.T6.enums.enumAlertType;
import com.projectt48.T6.model.modelAlert;
import com.projectt48.T7.internal.net.fakeServer;
import com.projectt48.T7.records.missedAlerts;
import com.projectt48.T7.records.result;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** {@code alertHistory}: the route, its parameter, and the alerts read as the stream reads them. */
public class alertHistoryTest {

    @Test
    public void theMissedAlertsComeSignedWithTheirIdTimeAndTheDaysKept() {
        final modelAlert alert = modelAlert.signed("k-request", enumAlertType.eventRequest, "a1", 1_800_000_000_000L, "{\"n\":1}");
        final fakeServer server = new fakeServer().answer("selectAlerts", fakeServer.ok(
                "\"Alerts\":[" + new Gson().toJson(alert) + "],\"Retention\":[{\"keepDays\":7}]"));
        final fakeServer.memory session = new fakeServer.memory("tok", null);
        final result<missedAlerts> missed = new alertHistory(server.transport(session)).missed(1_799_000_000_000L);

        assertTrue(missed.successful());
        assertEquals(1, missed.value().alerts().size());
        assertEquals(alert, missed.value().alerts().get(0));
        assertTrue(missed.value().alerts().get(0).verifiedWith("k-request"));
        assertEquals(7, missed.value().keepDays());
        assertEquals("1799000000000", server.requests.get(0).form().get("after"));
        assertEquals("tok", server.requests.get(0).token());
    }

    @Test
    public void onePageAsksForItsKindOnly() {
        final fakeServer server = new fakeServer().answer("selectAlerts", fakeServer.ok(""))
                .answer("selectAlerts", fakeServer.ok(""));
        final fakeServer.memory session = new fakeServer.memory("tok", null);
        final alertHistory history = new alertHistory(server.transport(session));
        assertTrue(history.missed(0, enumAlertType.eventReminder).successful());
        assertEquals("eventReminder", server.requests.get(0).form().get("kind"));
        assertEquals("0", server.requests.get(0).form().get("after"));
        // no kind: every kind, the parameter absent
        assertTrue(history.missed(5, null).successful());
        assertFalse(server.requests.get(1).form().containsKey("kind"));
    }

    @Test
    public void noAlertAndNoRetentionGiveAnEmptyListAndTheDefaultDays() {
        final fakeServer server = new fakeServer().answer("selectAlerts", fakeServer.ok(""))
                .answer("selectAlerts", fakeServer.refused("unknown"));
        final fakeServer.memory session = new fakeServer.memory("tok", null);
        final alertHistory history = new alertHistory(server.transport(session));
        final result<missedAlerts> missed = history.missed(-5);
        assertTrue(missed.value().alerts().isEmpty());
        assertEquals(alertHistory.DEFAULT_KEEP_DAYS, missed.value().keepDays());
        assertEquals("0", server.requests.get(0).form().get("after"));
        assertFalse(history.missed(0).successful());
    }
}
