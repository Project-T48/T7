package com.projectt48.T7.api;

import com.projectt48.T6.enums.enumEventPrivate;
import com.projectt48.T6.enums.enumEventRegistration;
import com.projectt48.T6.model.modelEventArrival;
import com.projectt48.T6.model.modelGroupEvent;
import com.projectt48.T7.internal.net.fakeServer;
import com.projectt48.T7.records.result;
import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** The events as T7 sends and reads them (HiF CARTE.md §4). */
public class eventsTest {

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
        event.setPlaceVisible(true);

        assertEquals("e1", on(server).create("u1", "g1", event, enumEventPrivate.url, "https://example.org/x").value());
        final String sent = server.requests.get(0).form().get("event");
        assertTrue(sent, sent.contains("\"title\":\"Picnic\"") && sent.contains("\"latitude\":48.85")
                && sent.contains("\"startsAt\":1000") && sent.contains("\"endsAt\":2000")
                && sent.contains("\"placeVisible\":true") && sent.contains("\"privateKind\":\"url\"")
                && sent.contains("\"privateValue\":\"https://example.org/x\""));
        assertEquals("g1", server.requests.get(0).form().get("idGroup"));
    }

    @Test
    public void withoutAPrivateContentNoValueTravels() {
        final fakeServer server = new fakeServer().answer("insertEvent", fakeServer.refused(events.REASON_ZONE));
        final result<String> refused = on(server).create("u1", "g1", new modelGroupEvent(), enumEventPrivate.none, "secret");
        assertEquals(events.REASON_ZONE, refused.reason());
        final String sent = server.requests.get(0).form().get("event");
        assertTrue(sent, sent.contains("\"privateKind\":\"none\"") && sent.contains("\"privateValue\":\"\"")
                && !sent.contains("secret"));
    }

    /** The card of an event in a group's chat reads it alone (HiF CONTENUS-CHAT.md, owner, 2026-12-07). */
    @Test
    public void oneEventForItsCardWithoutThePlaceItMayNotSee() {
        final fakeServer server = new fakeServer().answer("selectEvent", fakeServer.ok("\"GroupEvent\":[{\"idEvent\":\"e1\","
                + "\"title\":\"Picnic\",\"zone\":\"France\",\"placeShown\":false,\"latitude\":0,\"longitude\":0,"
                + "\"privateKind\":\"none\",\"registered\":3,\"myState\":\"none\"}]"));
        final modelGroupEvent event = on(server).one("u1", "e1").value();
        assertEquals("Picnic", event.getTitle());
        assertFalse(event.isPlaceShown());
        assertEquals(3, event.getRegistered());
        assertEquals("e1", server.requests.get(0).form().get("idEvent"));

        final fakeServer refusing = new fakeServer().answer("selectEvent", fakeServer.refused("access"));
        assertEquals("access", on(refusing).one("u1", "e1").reason());
    }

    @Test
    public void aListGivesTheEventsAndWhatConcernsTheAccount() {
        final fakeServer server = new fakeServer().answer("selectEvents", fakeServer.ok("\"GroupEvent\":[{\"idEvent\":\"e1\","
                + "\"idGroup\":\"g1\",\"idAuthor\":\"ana\",\"title\":\"Picnic\",\"startsAt\":1000,\"endsAt\":2000,"
                + "\"zone\":\"France\",\"placeVisible\":false,\"placeShown\":false,\"latitude\":0,\"longitude\":0,"
                + "\"privateKind\":\"text\",\"registered\":3,\"myState\":\"requested\",\"myArrived\":false,"
                + "\"requested\":[],\"accepted\":[],\"arrived\":[]},"
                + "{\"idEvent\":\"e2\",\"title\":\"Mine\",\"placeShown\":true,\"latitude\":48.85,\"longitude\":2.35,"
                + "\"privateKind\":\"none\",\"myState\":\"none\",\"requested\":[\"bob\"],\"accepted\":[\"carl\"],"
                + "\"arrived\":[\"carl\"]}]"));

        final List<modelGroupEvent> events = on(server).ofGroup("u1", "g1").value();

        assertEquals(2, events.size());
        final modelGroupEvent first = events.get(0);
        assertEquals(enumEventRegistration.requested, first.getMyState());
        assertFalse(first.isPlaceShown());
        assertEquals("France", first.getZone());
        assertEquals(3, first.getRegistered());
        assertEquals(enumEventPrivate.text, first.getPrivateKind());
        assertTrue(first.isPast(2000));
        final modelGroupEvent mine = events.get(1);
        assertTrue(mine.isPlaceShown());
        assertEquals(48.85, mine.getLatitude(), 0);
        assertEquals(List.of("bob"), mine.getRequested());
        assertEquals(List.of("carl"), mine.getArrived());
    }

    @Test
    public void aMemberAsksTheOrganiserDecidesAndARefusalIsAFailure() {
        final fakeServer server = new fakeServer()
                .answer("insertEventRequest", fakeServer.ok("\"Code_Return\":[{\"reussite\":\"ok\"}]"))
                .answer("insertEventRequest", fakeServer.refused(events.REASON_REFUSED))
                .answer("insertEventRequest", fakeServer.refused(events.REASON_WITHDRAWN))
                .answer("updateEventRequest", fakeServer.ok("\"Code_Return\":[{\"reussite\":\"ok\"}]"))
                .answer("deleteEventRequest", fakeServer.refused(events.REASON_REFUSED));

        assertTrue(on(server).request("u1", "e1").successful());
        assertEquals("e1", server.requests.get(0).form().get("idEvent"));
        assertEquals(events.REASON_REFUSED, on(server).request("u1", "e1").reason());
        assertEquals("a withdrawal is final", events.REASON_WITHDRAWN, on(server).request("u1", "e1").reason());
        assertTrue(on(server).decide("ana", "e1", "u1", events.decision.remove).successful());
        assertEquals("u1", server.requests.get(3).form().get("idTarget"));
        assertEquals("remove", server.requests.get(3).form().get("decision"));
        assertEquals(events.REASON_REFUSED, on(server).withdraw("u1", "e1").reason());
    }

    @Test
    public void anArrivalSendsThePositionAndGivesThePrivateContent() {
        final fakeServer server = new fakeServer()
                .answer("insertEventArrival", fakeServer.ok("\"EventArrival\":[{\"idEvent\":\"e1\",\"kind\":\"survey\","
                        + "\"value\":\"s1\",\"first\":true}]"))
                .answer("insertEventArrival", fakeServer.refused(events.REASON_FAR))
                .answer("deleteEvent", fakeServer.refused(events.REASON_REFUSED));

        final modelEventArrival arrival = on(server).arrive("u1", "e1", 48.85, 2.35).value();
        assertEquals(enumEventPrivate.survey, arrival.kind());
        assertEquals("s1", arrival.value());
        assertEquals("48.85", server.requests.get(0).form().get("latitude"));
        assertEquals("2.35", server.requests.get(0).form().get("longitude"));
        assertEquals(events.REASON_FAR, on(server).arrive("u1", "e1", 0, 0).reason());
        assertEquals(events.REASON_REFUSED, on(server).delete("u2", "e1").reason());
    }
}
