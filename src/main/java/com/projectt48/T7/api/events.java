package com.projectt48.T7.api;

import com.google.gson.JsonObject;
import com.projectt48.T6.enums.enumEventAnswer;
import com.projectt48.T6.enums.enumEventReminder;
import com.projectt48.T6.model.modelEventPresence;
import com.projectt48.T6.model.modelGroupEvent;
import com.projectt48.T7.part.reader;
import com.projectt48.T7.part.transport;
import com.projectt48.T7.records.result;
import com.projectt48.T7.records.serverResponse;
import org.jspecify.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The events of the groups (HiF APRES-TESTS.md §1, owner's answers of 2026-11-14): dated, with a place, created by a
 * member who bought the right to create complex contents (the group's creator too), for 5 points divided by the weight
 * of their circle. Read by the members whose law level is at least the author's; past ones for 30 days.
 *
 * <p>Presence, when the author asked for it: the author's phone shows {@link #qr} (it changes every 10 seconds), a
 * participant scans it and sends it with their precise position ({@link #presence}), within 250 m, from 30 minutes
 * before the start until the end.
 */
public final class events {

    /** Events are forbidden in this group (its content restriction). */
    public static final String REASON_FORBIDDEN = "forbidden_event";
    /** The account did not buy the right to create complex contents: {@code server().buyComplexContent} buys it. */
    public static final String REASON_COMPLEX = "complex";
    /** The rights could not be read: try again later. */
    public static final String REASON_RIGHTS = "rights";
    /** Not enough spendable points for an event. */
    public static final String REASON_POINTS = "points";
    /** The author has too many events not over yet in this group. */
    public static final String REASON_TOO_MANY = "too_many";
    /** The title is empty or longer than 120 characters. */
    public static final String REASON_TITLE = "title";
    /** The description is longer than 2 000 characters. */
    public static final String REASON_DESCRIPTION = "description";
    /** The place is missing or not a position. */
    public static final String REASON_PLACE = "place";
    /** The start is past, or more than a year away. */
    public static final String REASON_START = "start";
    /**
     * The end is not after the start, or the event lasts longer than the author's circle allows: its display hours read
     * as days, as for the surveys (HiF beta-30).
     */
    public static final String REASON_END = "end";
    /** A number of places below 0 or above 10 000. */
    public static final String REASON_PLACES = "places";
    /** No event, not a member, or a law level below the author's. */
    public static final String REASON_ACCESS = "access";
    /** The thirteenth circle keeps this account and the author apart. */
    public static final String REASON_CIRCLE13 = serverResponse.REASON_CIRCLE13;
    /** The event is over: no more answers. */
    public static final String REASON_PAST = "past";
    /** Only its author or the creator of its group deletes an event (HiF beta-30). */
    public static final String REASON_REFUSED = "refused";
    /** The author did not ask for a presence proof. */
    public static final String REASON_PROOF = "proof";
    /** Too early (more than 30 minutes before the start) or the event is over. */
    public static final String REASON_TIME = "time";
    /** Not the code of this event, or a code too old: scan it again. */
    public static final String REASON_CODE = "code";
    /** The position is missing or farther than 250 m from the place. */
    public static final String REASON_FAR = "far";
    /** The presence is already recorded. */
    public static final String REASON_PRESENT = "exist";

    private final transport transport;

    public events(transport transport) {
        this.transport = transport;
    }

    /**
     * Creates an event in a group.
     *
     * @param event its title, description, place, start, end, places and presence proof; the other fields are ignored
     * @return the id HiF gave it
     */
    public result<String> create(String idUser, String idGroup, modelGroupEvent event) {
        final JsonObject definition = new JsonObject();
        definition.addProperty("title", event.getTitle());
        definition.addProperty("description", event.getDescription());
        definition.addProperty("latitude", event.getLatitude());
        definition.addProperty("longitude", event.getLongitude());
        definition.addProperty("startsAt", event.getStartsAt());
        definition.addProperty("endsAt", event.getEndsAt());
        definition.addProperty("places", event.getPlaces());
        definition.addProperty("presenceProof", event.isPresenceProof());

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
     * Answers an event, or changes the answer or the reminder (none for « no »).
     *
     * @return true when the account waits for a place
     */
    public result<Boolean> answer(String idUser, String idEvent, enumEventAnswer answer, enumEventReminder reminder) {
        final Map<String, String> parameters = new LinkedHashMap<>();
        parameters.put("idUser", idUser);
        parameters.put("idEvent", idEvent);
        parameters.put("answer", answer.name());
        parameters.put("reminder", reminder.name());
        final serverResponse response = transport.call("insertEventAnswer", parameters);
        if (!response.successful()) return result.failure(response.reason());
        return result.success(reader.bool(response.data(), "Code_Return", "waiting"));
    }

    /** Its author or the creator of its group deletes an event; nothing is given back. */
    public result<Boolean> delete(String idUser, String idEvent) {
        final serverResponse response = transport.call("deleteEvent", Map.of("idUser", idUser, "idEvent", idEvent));
        return response.successful() ? result.success(Boolean.TRUE) : result.failure(response.reason());
    }

    /**
     * Proves the presence: the scanned code and the precise position, used by HiF for this check only.
     *
     * @param scanned what the QR said
     */
    public result<Boolean> presence(String idUser, String idEvent, String scanned, double latitude, double longitude) {
        final Map<String, String> parameters = new LinkedHashMap<>();
        parameters.put("idUser", idUser);
        parameters.put("idEvent", idEvent);
        parameters.put("code", scanned);
        parameters.put("latitude", Double.toString(latitude));
        parameters.put("longitude", Double.toString(longitude));
        final serverResponse response = transport.call("insertEventPresence", parameters);
        return response.successful() ? result.success(Boolean.TRUE) : result.failure(response.reason());
    }

    /**
     * How far this device's clock is from the server's, from an event just read: add it to the device's time before
     * computing the code.
     *
     * @param receivedAt the device's time when the answer arrived
     */
    public static long clockOffset(modelGroupEvent event, long receivedAt) {
        return event.getServerTime() > 0 ? event.getServerTime() - receivedAt : 0L;
    }

    /**
     * What the author's QR shows now; empty when this account did not receive the secret (not the author, or no
     * presence proof).
     *
     * @param deviceNow   this device's time
     * @param clockOffset {@link #clockOffset}
     */
    public static String qr(modelGroupEvent event, long deviceNow, long clockOffset) {
        if (event.getPresenceSecret().isEmpty()) return "";
        return modelEventPresence.payload(event.getIdEvent(), event.getPresenceSecret(), deviceNow + clockOffset);
    }

    /** Is this scanned text the code of an event (and of which)? {@code null} otherwise. */
    public static @Nullable String scannedEvent(@Nullable String scanned) {
        final modelEventPresence presence = modelEventPresence.parse(scanned);
        return presence == null ? null : presence.idEvent();
    }
}
