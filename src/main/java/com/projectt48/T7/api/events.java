package com.projectt48.T7.api;

import com.google.gson.JsonObject;
import com.projectt48.T6.enums.enumEventPrivate;
import com.projectt48.T6.model.modelEventArrival;
import com.projectt48.T6.model.modelGroupEvent;
import com.projectt48.T7.internal.net.reader;
import com.projectt48.T7.internal.net.transport;
import com.projectt48.T7.records.result;
import com.projectt48.T7.records.serverResponse;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The events of the groups (HiF CARTE.md §4, owner's answers of 2026-11-15): a rendezvous place on the map inside a
 * zone the HiF serves, dates, created by a member who bought the right to create complex contents, for 5 points divided
 * by the weight of their circle. Read by whoever may read the group (its type decides); past ones for 30 days.
 *
 * <ul>
 *   <li>The place is hidden by default: the organiser and the accepted registrants receive it, the others the name of
 *   its zone and the number of registrants ({@link modelGroupEvent#isPlaceShown()}).</li>
 *   <li>A member asks to register ({@link #request}); the organiser accepts, refuses or takes back ({@link #decide}).
 *   A refusal is final for the member; withdrawing ({@link #withdraw}) is final for everyone, like leaving a
 *   group.</li>
 *   <li>An accepted registrant on the spot ({@link #arrive}: the precise position within 250 m, from 30 minutes before
 *   the start until the end) receives the private content of the organiser, if any: a text, an https address or a
 *   survey of the group, shown as a QR and a button to open it.</li>
 * </ul>
 *
 * <p>Every call answers {@link #REASON_DISABLED} while the HiF does not offer the map.
 */
public final class events {

    /** The HiF does not offer the map (its « carte » content is off). */
    public static final String REASON_DISABLED = "disabled";
    /** Events are forbidden in this group (its content restriction). */
    public static final String REASON_FORBIDDEN = "forbidden_event";
    /** The account did not buy the right to create complex contents: {@code server().buyComplexContent} buys it. */
    public static final String REASON_COMPLEX = "complex";
    /** The rights could not be read: try again later. */
    public static final String REASON_RIGHTS = "rights";
    /** Not enough spendable points for an event. */
    public static final String REASON_POINTS = "points";
    /** The organiser has too many events not over yet in this group. */
    public static final String REASON_TOO_MANY = "too_many";
    /** The title is empty or longer than 120 characters. */
    public static final String REASON_TITLE = "title";
    /** The description is longer than 2 000 characters. */
    public static final String REASON_DESCRIPTION = "description";
    /** The place is missing or not a position. */
    public static final String REASON_PLACE = "place";
    /** The place is outside the zones the HiF serves. */
    public static final String REASON_ZONE = "zone";
    /** The start is past, or more than a year away. */
    public static final String REASON_START = "start";
    /**
     * The end is not after the start, or the event lasts longer than the organiser's circle allows: its display hours
     * read as days, as for the surveys.
     */
    public static final String REASON_END = "end";
    /**
     * The private content is not one: an empty text or one longer than 1 000 characters, an address that is not https
     * (500 characters at most), a survey that is not one of the group.
     */
    public static final String REASON_PRIVATE = "privateContent";
    /** No event, or a group this account may not read. */
    public static final String REASON_ACCESS = "access";
    /** The thirteenth circle keeps this account and the organiser (or the member) apart. */
    public static final String REASON_CIRCLE13 = serverResponse.REASON_CIRCLE13;

    /** The group is read only: its creator entered the Underground (HiF UNDERGROUND.md §6.4). */
    public static final String REASON_GROUP_FROZEN = serverResponse.REASON_GROUP_FROZEN;
    /** The conversation is only read by this account, in the 13th circle ({@link serverResponse#REASON_CONVERSATION_LOCKED}). */
    public static final String REASON_CONVERSATION_LOCKED = serverResponse.REASON_CONVERSATION_LOCKED;
    /** The event is over. */
    public static final String REASON_PAST = "past";
    /**
     * Not allowed: only the organiser answers a registration, only the organiser or the creator of the group deletes an
     * event; for a request, the organiser refused it (final); for a withdrawal, nothing to withdraw.
     */
    public static final String REASON_REFUSED = "refused";
    /** The organiser does not register to their own event. */
    public static final String REASON_AUTHOR = "author";
    /** Already asked, or already registered. */
    public static final String REASON_EXIST = "exist";
    /** The member withdrew from this event: final, like leaving a group (owner, 2026-11-15). */
    public static final String REASON_WITHDRAWN = "withdrawn";
    /** The decision does not apply to the registration as it is (nobody asked, already accepted...). */
    public static final String REASON_STATE = "state";
    /** Arrival: not an accepted registrant. */
    public static final String REASON_REGISTERED = "registered";
    /** Arrival: too early (more than 30 minutes before the start) or the event is over. */
    public static final String REASON_TIME = "time";
    /** Arrival: the position is missing or farther than 250 m from the place. */
    public static final String REASON_FAR = "far";

    /** What the organiser answers to a registration. */
    public enum decision {
        accept, refuse,
        /** Takes an accepted registrant back: they are refused from then on. */
        remove
    }

    private final transport transport;

    events(transport transport) {
        this.transport = transport;
    }

    /**
     * Creates an event in a group.
     *
     * @param event        its title, description, place, start, end and whether the place is shown to all; the other
     *                     fields are ignored
     * @param privateValue the text, the https address or the id of a survey of the group, for {@code privateKind}
     * @return the id HiF gave it
     */
    public result<String> create(String idUser, String idGroup, modelGroupEvent event, enumEventPrivate privateKind,
                                 String privateValue) {
        final JsonObject definition = new JsonObject();
        definition.addProperty("title", event.getTitle());
        definition.addProperty("description", event.getDescription());
        definition.addProperty("latitude", event.getLatitude());
        definition.addProperty("longitude", event.getLongitude());
        definition.addProperty("startsAt", event.getStartsAt());
        definition.addProperty("endsAt", event.getEndsAt());
        definition.addProperty("placeVisible", event.isPlaceVisible());
        definition.addProperty("privateKind", privateKind.name());
        definition.addProperty("privateValue", privateKind == enumEventPrivate.none ? "" : privateValue);

        final Map<String, String> parameters = new LinkedHashMap<>();
        parameters.put("idUser", idUser);
        parameters.put("idGroup", idGroup);
        parameters.put("event", definition.toString());
        final serverResponse response = transport.call("insertEvent", parameters);
        if (!response.successful()) return result.failure(response.reason());
        final String id = reader.text(response.data(), "Code_Return", "idEvent");
        return id == null ? result.failure(serverResponse.REASON_UNREADABLE) : result.success(id);
    }

    /** The events of a group this account may read: the coming ones soonest first, then the past ones. */
    public result<List<modelGroupEvent>> ofGroup(String idUser, String idGroup) {
        final serverResponse response = transport.call("selectEvents", Map.of("idUser", idUser, "idGroup", idGroup));
        if (!response.successful()) return result.failure(response.reason());
        return result.success(reader.list(response.data(), "GroupEvent", modelGroupEvent.class));
    }

    /**
     * One event, as {@link #ofGroup} gives it, for its card in a group's chat (HiF CONTENUS-CHAT.md): the place only
     * for who may see it, as in the list.
     */
    public result<modelGroupEvent> one(String idUser, String idEvent) {
        final serverResponse response = transport.call("selectEvent", Map.of("idUser", idUser, "idEvent", idEvent));
        if (!response.successful()) return result.failure(response.reason());
        final modelGroupEvent event = reader.first(response.data(), "GroupEvent", modelGroupEvent.class);
        return event == null ? result.failure(serverResponse.REASON_UNREADABLE) : result.success(event);
    }

    /** Asks to register to an event; the organiser is told and answers. */
    public result<Boolean> request(String idUser, String idEvent) {
        return done(transport.call("insertEventRequest", Map.of("idUser", idUser, "idEvent", idEvent)));
    }

    /** The organiser accepts, refuses or takes back a member's registration; the member is told. */
    public result<Boolean> decide(String idUser, String idEvent, String idMember, decision decision) {
        final Map<String, String> parameters = new LinkedHashMap<>();
        parameters.put("idUser", idUser);
        parameters.put("idEvent", idEvent);
        parameters.put("idTarget", idMember);
        parameters.put("decision", decision.name());
        return done(transport.call("updateEventRequest", parameters));
    }

    /**
     * Withdraws a request or a registration, for good: like leaving a group, the member cannot ask again and the
     * organiser cannot accept them any more. A refusal stays.
     */
    public result<Boolean> withdraw(String idUser, String idEvent) {
        return done(transport.call("deleteEventRequest", Map.of("idUser", idUser, "idEvent", idEvent)));
    }

    /**
     * Tells HiF the accepted registrant is on the spot, with the precise position (used by HiF for this check only:
     * neither kept nor logged).
     *
     * @return the private content of the organiser ({@code none}: the arrival is only noted)
     */
    public result<modelEventArrival> arrive(String idUser, String idEvent, double latitude, double longitude) {
        final Map<String, String> parameters = new LinkedHashMap<>();
        parameters.put("idUser", idUser);
        parameters.put("idEvent", idEvent);
        parameters.put("latitude", Double.toString(latitude));
        parameters.put("longitude", Double.toString(longitude));
        final serverResponse response = transport.call("insertEventArrival", parameters);
        if (!response.successful()) return result.failure(response.reason());
        final modelEventArrival arrival = reader.first(response.data(), "EventArrival", modelEventArrival.class);
        return arrival == null || arrival.kind() == null ? result.failure(serverResponse.REASON_UNREADABLE)
                : result.success(arrival);
    }

    /** Its organiser or the creator of its group deletes an event; nothing is given back. */
    public result<Boolean> delete(String idUser, String idEvent) {
        return done(transport.call("deleteEvent", Map.of("idUser", idUser, "idEvent", idEvent)));
    }

    private static result<Boolean> done(serverResponse response) {
        return response.successful() ? result.success(Boolean.TRUE) : result.failure(response.reason());
    }
}
