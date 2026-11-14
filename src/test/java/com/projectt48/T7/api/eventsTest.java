package com.projectt48.T7.api;

import com.projectt48.T6.enums.enumEventAnswer;
import com.projectt48.T6.enums.enumEventReminder;
import com.projectt48.T6.model.modelEventPresence;
import com.projectt48.T6.model.modelGroupEvent;
import com.projectt48.T7.part.fakeServer;
import com.projectt48.T7.records.result;
import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/** The events as T7 sends and reads them (HiF APRES-TESTS.md §1). */
public class eventsTest {

    private static final String SECRET = "00112233445566778899aabbccddeeff00112233";

    private static events on(fakeServer server) {
        return new events(server.transport(new fakeServer.memory("t", null)));
    }

    @Test
    public void anEventIsSentAsItsDefinitionAndGivesItsId() {
        final fakeServer server = new fakeServer().answer("insertEvent",
                fakeServer.ok("\"Code_Return\":[{\"reussite\":\"ok\",\"idEvent\":\"e1\",\"cost\":2.5}]"));
        final modelGroupEvent event = new modelGroupEvent();
        event.setTitle("Picnic");
        event.setDescription("Bring food");
        event.setLatitude(48.85);
        event.setLongitude(2.35);
        event.setStartsAt(1000L);
        event.setEndsAt(2000L);
        event.setPlaces(12);
        event.setPresenceProof(true);

        assertEquals("e1", on(server).create("u1", "g1", event).value());
        final String sent = server.requests.get(0).form().get("event");
        assertTrue(sent, sent.contains("\"title\":\"Picnic\"") && sent.contains("\"latitude\":48.85")
                && sent.contains("\"startsAt\":1000") && sent.contains("\"endsAt\":2000") && sent.contains("\"places\":12")
                && sent.contains("\"presenceProof\":true"));
        assertEquals("g1", server.requests.get(0).form().get("idGroup"));
    }

    @Test
    public void aListGivesTheEventsWithTheAnswersAndWhatConcernsTheAccount() {
        final fakeServer server = new fakeServer().answer("selectEvents", fakeServer.ok("\"GroupEvent\":[{\"idEvent\":\"e1\","
                + "\"idGroup\":\"g1\",\"idAuthor\":\"ana\",\"title\":\"Picnic\",\"latitude\":48.85,\"longitude\":2.35,"
                + "\"startsAt\":1000,\"endsAt\":2000,\"places\":1,\"presenceProof\":true,\"presenceSecret\":\"\","
                + "\"presenceStepMs\":10000,\"serverTime\":900,\"coming\":[\"bob\"],\"waiting\":[\"u1\"],\"maybe\":[],"
                + "\"comingCount\":1,\"waitingCount\":1,\"maybeCount\":0,\"noCount\":2,\"present\":[],"
                + "\"myAnswer\":\"yes\",\"myReminder\":\"hour\",\"myWaiting\":true,\"myPresent\":false},"
                + "{\"idEvent\":\"e2\",\"title\":\"Later\",\"myAnswer\":null,\"myReminder\":\"none\"}]"));

        final List<modelGroupEvent> events = on(server).ofGroup("u1", "g1").value();

        assertEquals(2, events.size());
        final modelGroupEvent first = events.get(0);
        assertEquals(enumEventAnswer.yes, first.getMyAnswer());
        assertEquals(enumEventReminder.hour, first.getMyReminder());
        assertTrue(first.isMyWaiting());
        assertTrue(first.isFull());
        assertEquals(List.of("bob"), first.getComing());
        assertEquals(2, first.getNoCount());
        assertTrue(first.isOngoing(1500));
        assertTrue(first.isPast(2000));
        assertNull(events.get(1).getMyAnswer());
    }

    @Test
    public void anAnswerSaysWhetherTheAccountWaitsAndARefusalIsAFailure() {
        final fakeServer server = new fakeServer()
                .answer("insertEventAnswer", fakeServer.ok("\"Code_Return\":[{\"reussite\":\"ok\",\"waiting\":true}]"))
                .answer("insertEventAnswer", fakeServer.refused(events.REASON_PAST));

        assertTrue(on(server).answer("u1", "e1", enumEventAnswer.yes, enumEventReminder.day).value());
        assertEquals("yes", server.requests.get(0).form().get("answer"));
        assertEquals("day", server.requests.get(0).form().get("reminder"));
        final result<Boolean> late = on(server).answer("u1", "e1", enumEventAnswer.no, enumEventReminder.none);
        assertFalse(late.successful());
        assertEquals(events.REASON_PAST, late.reason());
    }

    @Test
    public void theAuthorsQrUsesTheServersClockAndIsReadBack() {
        final modelGroupEvent event = new modelGroupEvent();
        event.setIdEvent("e1");
        event.setPresenceSecret(SECRET);
        event.setServerTime(1_000_000L);

        // this device is 25 seconds late
        final long offset = events.clockOffset(event, 975_000L);
        assertEquals(25_000L, offset);
        final String qr = events.qr(event, 980_000L, offset);
        assertEquals(modelEventPresence.payload("e1", SECRET, 1_005_000L), qr);
        assertEquals("e1", events.scannedEvent(qr));
        assertNull(events.scannedEvent("https://example.org"));

        final modelGroupEvent notAuthor = new modelGroupEvent();
        notAuthor.setIdEvent("e1");
        assertEquals("", events.qr(notAuthor, 1L, 0L));
        assertEquals(0L, events.clockOffset(notAuthor, 5L));
    }

    @Test
    public void presenceSendsTheCodeAndThePositionAndDeletionIsTheAuthors() {
        final fakeServer server = new fakeServer()
                .answer("insertEventPresence", fakeServer.ok("\"Code_Return\":[{\"reussite\":\"ok\"}]"))
                .answer("insertEventPresence", fakeServer.refused(events.REASON_FAR))
                .answer("deleteEvent", fakeServer.refused(events.REASON_REFUSED));

        assertTrue(on(server).presence("u1", "e1", "hifevent:e1:1:123456", 48.85, 2.35).successful());
        assertEquals("hifevent:e1:1:123456", server.requests.get(0).form().get("code"));
        assertEquals("48.85", server.requests.get(0).form().get("latitude"));
        assertEquals(events.REASON_FAR, on(server).presence("u1", "e1", "x", 0, 0).reason());
        assertEquals(events.REASON_REFUSED, on(server).delete("u2", "e1").reason());
    }
}
