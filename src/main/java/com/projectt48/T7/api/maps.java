package com.projectt48.T7.api;

import com.projectt48.T6.model.modelCity;
import com.projectt48.T6.model.modelMapZone;
import com.projectt48.T6.model.modelMessageLocation;
import com.projectt48.T7.internal.net.reader;
import com.projectt48.T7.internal.net.transport;
import com.projectt48.T7.records.result;
import com.projectt48.T7.records.serverResponse;
import org.jspecify.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The map (HiF APRES-TESTS.md §1, CARTE.md): HiF serves its own tiles, style and glyphs, and tells the city of an
 * account and the city of a group (the localisation, CARTE.md §3). T8 never calls an outside service.
 *
 * <p>The tiles, the style and the glyphs are plain GET requests the map library makes itself: the host adds the session
 * token ({@link #TOKEN_HEADER}) to every address {@link #needsToken} accepts, and to no other. The style is fetched once
 * from {@link #styleUrl()}, then given to the library after {@link #resolveStyle} put the server's address in it.
 *
 * <p>Privacy (owner, 2026-11-15): HiF never keeps an address. The city of an account is kept only while it shares it,
 * with a salted print of its network to know when it changed; the city of a group only when its creator chose it.
 */
public final class maps {

    public static final String TOKEN_HEADER = com.projectt48.T7.internal.net.transport.HEADER_TOKEN;
    /** What the addresses of the style start with, until {@link #resolveStyle} replaces it. */
    public static final String BASE_PLACEHOLDER = "{base}";
    /** No city for the address (a private address, or HiF has no DB-IP file yet). */
    public static final String REASON_LOCATED = "located";
    /** Only the creator of a group removes its city. */
    public static final String REASON_CREATOR = "creator";
    /** A value that is not one. */
    public static final String REASON_VAR = "var";
    /** The localisation needs the right « contenus complexes » (HiF CARTE.md §2). */
    public static final String REASON_COMPLEX = "complex";
    /** The administration switched the map off. */
    public static final String REASON_DISABLED = "disabled";
    /** Not allowed to read this group. */
    public static final String REASON_ACCESS = "access";
    /** The group forbids locations (its content restriction). */
    public static final String REASON_FORBIDDEN_LOCATION = "forbidden_location";
    /** A precise position that is not one. */
    public static final String REASON_PLACE = "place";
    /** The message already has its location. */
    public static final String REASON_EXIST = "exist";
    /** The location of this message is not recorded yet: the sender announces the message first. Ask again. */
    public static final String REASON_NONE = "none";
    /** The thirteenth circle keeps this account and the sender apart. */
    public static final String REASON_CIRCLE13 = serverResponse.REASON_CIRCLE13;

    /** The group is read only: its creator entered the Underground (HiF UNDERGROUND.md §6.4). */
    public static final String REASON_GROUP_FROZEN = serverResponse.REASON_GROUP_FROZEN;
    /** The conversation is only read by this account, in the 13th circle ({@link serverResponse#REASON_CONVERSATION_LOCKED}). */
    public static final String REASON_CONVERSATION_LOCKED = serverResponse.REASON_CONVERSATION_LOCKED;
    /** The rights could not be read: try again later. */
    public static final String REASON_RIGHTS = "rights";

    private static final String[] MAP_ROUTES = {"mapTile", "mapStyle", "mapFont"};

    private final transport transport;
    private final String baseUrl;

    maps(transport transport, String baseUrl) {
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

    /** The city this account shares, if any ({@code shared} false otherwise). */
    public result<modelCity> myCity(String idUser) {
        return city(transport.call("selectMyCity", Map.of("idUser", idUser)));
    }

    /**
     * Starts or stops sharing the city of this account (HiF CARTE.md §3.1, off by default). Starting reads the city of
     * the address this call comes from, then of each connection to the master server; stopping erases it.
     *
     * @return the city now shared; a failure {@link #REASON_COMPLEX} without the right « contenus complexes »,
     *         {@link #REASON_DISABLED} while the map is switched off
     */
    public result<modelCity> shareMyCity(String idUser, boolean share) {
        final Map<String, String> parameters = new LinkedHashMap<>();
        parameters.put("idUser", idUser);
        parameters.put("share", Boolean.toString(share));
        return city(transport.call("updateMyCity", parameters));
    }

    /** The city another account shares, as whoever sees its public profile sees it ({@code shared} false otherwise). */
    public result<modelCity> userCity(String idUser, String idTarget) {
        final Map<String, String> parameters = new LinkedHashMap<>();
        parameters.put("idUser", idUser);
        parameters.put("idTarget", idTarget);
        return city(transport.call("selectUserCity", parameters));
    }

    /** The city where a group was created, for whoever may read the group ({@code shared} false: none). */
    public result<modelCity> groupCity(String idUser, String idGroup) {
        final Map<String, String> parameters = new LinkedHashMap<>();
        parameters.put("idUser", idUser);
        parameters.put("idGroup", idGroup);
        return city(transport.call("selectGroupCity", parameters));
    }

    /** The creator removes the city of their group, for good ({@link #REASON_CREATOR} for anyone else). */
    public result<Boolean> removeGroupCity(String idUser, String idGroup) {
        final Map<String, String> parameters = new LinkedHashMap<>();
        parameters.put("idUser", idUser);
        parameters.put("idGroup", idGroup);
        return done(transport.call("deleteGroupCity", parameters));
    }

    /**
     * Records the location of a message just announced in a group (HiF CARTE.md §4.1, media {@code complexMap}): HiF
     * reads the city from the address this call comes from itself, and keeps the precise position when there is one.
     *
     * @param latitude  the precise position of the phone, {@code null} for the city only
     * @return the location as the members will read it; a failure {@link #REASON_LOCATED} when there is neither a city
     *         nor a position, {@link #REASON_FORBIDDEN_LOCATION}, {@link #REASON_COMPLEX}, {@link #REASON_DISABLED}
     */
    public result<modelMessageLocation> sendLocation(String idUser, String idGroup, String idMessage, String idMedia,
                                                     @Nullable Double latitude, @Nullable Double longitude) {
        final Map<String, String> parameters = new LinkedHashMap<>();
        parameters.put("idUser", idUser);
        parameters.put("idGroup", idGroup);
        parameters.put("idMessage", idMessage);
        parameters.put("idMedia", idMedia);
        if (latitude != null && longitude != null) {
            parameters.put("latitude", Double.toString(latitude));
            parameters.put("longitude", Double.toString(longitude));
        }
        return location(transport.call("insertMessageLocation", parameters));
    }

    /**
     * The location of a message, for whoever may read the messages of its group; {@link #REASON_NONE} while the sender
     * has not recorded it yet.
     */
    public result<modelMessageLocation> messageLocation(String idUser, String idMessage) {
        final Map<String, String> parameters = new LinkedHashMap<>();
        parameters.put("idUser", idUser);
        parameters.put("idMessage", idMessage);
        return location(transport.call("selectMessageLocation", parameters));
    }

    private static result<modelMessageLocation> location(serverResponse response) {
        if (!response.successful()) return result.failure(response.reason());
        final modelMessageLocation location = reader.first(response.data(), "MessageLocation", modelMessageLocation.class);
        return location == null ? result.failure(serverResponse.REASON_UNREADABLE) : result.success(location);
    }

    private static result<modelCity> city(serverResponse response) {
        if (!response.successful()) return result.failure(response.reason());
        final modelCity city = reader.first(response.data(), "City", modelCity.class);
        return city == null ? result.failure(serverResponse.REASON_UNREADABLE) : result.success(city);
    }

    private static result<Boolean> done(serverResponse response) {
        return response.successful() ? result.success(Boolean.TRUE) : result.failure(response.reason());
    }
}
