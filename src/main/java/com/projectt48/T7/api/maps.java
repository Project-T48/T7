package com.projectt48.T7.api;

import com.projectt48.T6.model.modelAroundCentre;
import com.projectt48.T6.model.modelGroupAround;
import com.projectt48.T6.model.modelMapZone;
import com.projectt48.T7.part.reader;
import com.projectt48.T7.part.transport;
import com.projectt48.T7.records.result;
import com.projectt48.T7.records.serverResponse;
import org.jspecify.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The map (HiF APRES-TESTS.md §1): HiF serves its own tiles, style and glyphs, and finds the groups placed around a
 * point. T8 never calls an outside service.
 *
 * <p>The tiles, the style and the glyphs are plain GET requests the map library makes itself: the host adds the session
 * token ({@link #TOKEN_HEADER}) to every address {@link #needsToken} accepts, and to no other. The style is fetched once
 * from {@link #styleUrl()}, then given to the library after {@link #resolveStyle} put the server's address in it.
 *
 * <p>Privacy (owner, 2026-11-14): without a precise position chosen by the user, HiF places them by the city of their
 * IP, which it forgets at once; a precise position goes only when the user chooses it, each time.
 */
public final class maps {

    public static final String TOKEN_HEADER = com.projectt48.T7.part.transport.HEADER_TOKEN;
    /** What the addresses of the style start with, until {@link #resolveStyle} replaces it. */
    public static final String BASE_PLACEHOLDER = "{base}";
    /** The radii « autour de moi » offers, in kilometres. */
    public static final List<Integer> RADII = List.of(5, 20, 50, 100);
    public static final int DEFAULT_RADIUS = 20;

    /** Neither a precise position nor a city for the IP (a private address, or HiF has no DB-IP file yet). */
    public static final String REASON_LOCATED = "located";
    /** Only the creator of a group places it. */
    public static final String REASON_CREATOR = "creator";
    /** A position that is not one. */
    public static final String REASON_VAR = "var";

    private static final String[] MAP_ROUTES = {"mapTile", "mapStyle", "mapFont"};

    private final transport transport;
    private final String baseUrl;

    public maps(transport transport, String baseUrl) {
        this.transport = transport;
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
    }

    /** Where the style of the map is read (GET, with the token). */
    public String styleUrl() {
        return baseUrl + "/mapStyle";
    }

    /** The style as HiF sent it, its addresses now on this server. */
    public String resolveStyle(String style) {
        return style.replace(BASE_PLACEHOLDER, baseUrl);
    }

    /** Does this address of the map library go to this HiF's map, and so carry the session token? */
    public boolean needsToken(@Nullable String url) {
        if (url == null) return false;
        for (String route : MAP_ROUTES) {
            final String start = baseUrl + "/" + route;
            if (url.equals(start) || url.startsWith(start + "?")) return true;
        }
        return false;
    }

    /** The caller's city by its IP (never the address), the zone of the map, the tiles, the attributions. */
    public result<modelMapZone> zone(String idUser) {
        final serverResponse response = transport.call("selectMapZone", Map.of("idUser", idUser));
        if (!response.successful()) return result.failure(response.reason());
        final modelMapZone zone = reader.first(response.data(), "MapZone", modelMapZone.class);
        return zone == null ? result.failure(serverResponse.REASON_UNREADABLE) : result.success(zone);
    }

    /** What « autour de moi » found: where it looked, and the groups nearest first. */
    public record around(modelAroundCentre centre, List<modelGroupAround> groups) {
    }

    /**
     * The public and protected groups placed within the radius, nearest first.
     *
     * @param radius    5, 20, 50 or 100 km; HiF takes 20 for any other
     * @param latitude  the precise position, only when the user chose to send it; {@code null} for the city of the IP
     * @param longitude likewise
     */
    public result<around> groupsAround(String idUser, int radius, @Nullable Double latitude, @Nullable Double longitude) {
        final Map<String, String> parameters = new LinkedHashMap<>();
        parameters.put("idUser", idUser);
        parameters.put("radius", Integer.toString(radius));
        if (latitude != null && longitude != null) {
            parameters.put("latitude", Double.toString(latitude));
            parameters.put("longitude", Double.toString(longitude));
        }
        final serverResponse response = transport.call("selectGroupsAround", parameters);
        if (!response.successful()) return result.failure(response.reason());
        final modelAroundCentre centre = reader.first(response.data(), "AroundCentre", modelAroundCentre.class);
        if (centre == null) return result.failure(serverResponse.REASON_UNREADABLE);
        return result.success(new around(centre, reader.list(response.data(), "GroupsAround", modelGroupAround.class)));
    }

    /** The creator places their group on the map. */
    public result<Boolean> placeGroup(String idUser, String idGroup, double latitude, double longitude) {
        final Map<String, String> parameters = new LinkedHashMap<>();
        parameters.put("idUser", idUser);
        parameters.put("idGroup", idGroup);
        parameters.put("latitude", Double.toString(latitude));
        parameters.put("longitude", Double.toString(longitude));
        return done(transport.call("updateGroupPlace", parameters));
    }

    /** The creator takes their group off the map. */
    public result<Boolean> removeGroupPlace(String idUser, String idGroup) {
        return done(transport.call("updateGroupPlace", Map.of("idUser", idUser, "idGroup", idGroup)));
    }

    private static result<Boolean> done(serverResponse response) {
        return response.successful() ? result.success(Boolean.TRUE) : result.failure(response.reason());
    }
}
