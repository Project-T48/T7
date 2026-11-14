package com.projectt48.T7.api;

import com.projectt48.T6.enums.enumPositionSharing;
import com.projectt48.T6.model.modelSharedPosition;
import com.projectt48.T7.part.reader;
import com.projectt48.T7.part.transport;
import com.projectt48.T7.records.result;
import com.projectt48.T7.records.serverResponse;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The positions shared in a group (HiF APRES-TESTS.md §1, beta-33; owner 2026-11-14: once, or followed for 15 minutes,
 * 1 hour or 8 hours, seen by all the members of the group, kept in HiF's memory only). The other members connected
 * receive each position at once on the stream (alert {@code position}, {@link alerts#position}).
 */
public final class positions {

    /** The group or the administration forbids the locations. */
    public static final String REASON_FORBIDDEN = "forbidden_location";
    /** The administration switched the map off. */
    public static final String REASON_DISABLED = "disabled";
    /** Not a member of the group. */
    public static final String REASON_ACCESS = "access";

    private final transport transport;

    public positions(transport transport) {
        this.transport = transport;
    }

    /**
     * Shares where this account is, or where it moved while followed (send again in the same mode: the sharing goes on
     * to its end).
     *
     * @param accuracy the radius of the fix in metres, 0 when unknown
     * @return the position as HiF keeps it, with the end of the sharing
     */
    public result<modelSharedPosition> share(String idUser, String idGroup, double latitude, double longitude,
                                             float accuracy, enumPositionSharing mode) {
        final Map<String, String> parameters = new LinkedHashMap<>();
        parameters.put("idUser", idUser);
        parameters.put("idGroup", idGroup);
        parameters.put("latitude", Double.toString(latitude));
        parameters.put("longitude", Double.toString(longitude));
        parameters.put("accuracy", Float.toString(accuracy));
        parameters.put("mode", mode.name());
        final serverResponse response = transport.call("insertSharedPosition", parameters);
        if (!response.successful()) return result.failure(response.reason());
        final modelSharedPosition kept = reader.first(response.data(), "SharedPosition", modelSharedPosition.class);
        return kept == null ? result.failure(serverResponse.REASON_UNREADABLE) : result.success(kept);
    }

    /** Stops sharing in this group; the other members are told. */
    public result<Boolean> stop(String idUser, String idGroup) {
        final serverResponse response = transport.call("deleteSharedPosition", Map.of("idUser", idUser, "idGroup", idGroup));
        return response.successful() ? result.success(Boolean.TRUE) : result.failure(response.reason());
    }

    /** The positions of the group still shown. */
    public result<List<modelSharedPosition>> ofGroup(String idUser, String idGroup) {
        final serverResponse response = transport.call("selectSharedPositions", Map.of("idUser", idUser, "idGroup", idGroup));
        if (!response.successful()) return result.failure(response.reason());
        return result.success(reader.list(response.data(), "SharedPosition", modelSharedPosition.class));
    }
}
