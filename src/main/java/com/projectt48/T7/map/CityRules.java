package com.projectt48.T7.map;

import com.projectt48.T6.model.modelCircleRights;
import com.projectt48.T6.model.modelCity;
import com.projectt48.T6.model.modelMapZone;
import com.projectt48.T7.internal.map.Cities;
import org.jspecify.annotations.Nullable;

/**
 * What the localisation shows of a city and who may use it (HiF CARTE.md §3; owner, 2026-12-06: the rules of HiF live in
 * T7, the host keeps the text and the layout). T8 {@code map.CityRules} before T7 1.16.0.
 */
public interface CityRules {

    /** « Lyon (FR) », « Lyon », or an empty text for a city not known. */
    static String label(@Nullable modelCity city) {
        return Cities.label(city);
    }

    /** Is there a city to show at all (shared, and known)? */
    static boolean shows(@Nullable modelCity city) {
        return Cities.shows(city);
    }

    /**
     * May a mini-map be drawn? HiF serves the zone of the city (CARTE.md, condition 2) and the map is offered (condition
     * 1); otherwise only the name is shown.
     */
    static boolean drawsMap(@Nullable modelCity city, boolean mapOffered) {
        return Cities.drawsMap(city, mapOffered);
    }

    /**
     * May the account use the city (share its own, search groups by city, give a new group its city)? HiF asks the
     * right « contenus complexes » (CARTE.md §3.1); {@code null} rights, not read yet, give no right.
     */
    static boolean allowed(@Nullable modelCircleRights rights) {
        return Cities.allowed(rights);
    }

    /**
     * Where HiF's map stands for a place (owner, 2026-12-06: « un système indiquant clairement que HiF ne couvre pas la
     * zone de demande au lieu d'induire en erreur l'user sur un possible bug »). T7 1.17.0.
     */
    enum Coverage {
        /** HiF serves the map here (or cannot tell: HiF decides). */
        COVERED,
        /** HiF has no extract of map at all yet: only the points can be shown. */
        NO_TILES,
        /** HiF serves map zones, but not this one: say it, never show an empty map as if it were loading. */
        OUTSIDE
    }

    /**
     * The city is shown and the map is offered, but HiF does not serve its zone: no mini-map, and the host says why
     * (it looked like a mini-map that failed to load).
     */
    static boolean uncovered(@Nullable modelCity city, boolean mapOffered) {
        return Cities.uncovered(city, mapOffered);
    }

    /**
     * Is this position inside the rectangle of the zones HiF serves (a first check before HiF's own, which knows each
     * zone)? A zone without a rectangle lets everything through: HiF decides. T8 {@code MapRules.inside} before T7
     * 1.17.0.
     */
    static boolean inside(@Nullable modelMapZone zone, double latitude, double longitude) {
        return Cities.inside(zone, latitude, longitude);
    }

    /** What HiF's map gives at this place: {@link Coverage#NO_TILES} first, then {@link Coverage#OUTSIDE}. */
    static Coverage coverage(@Nullable modelMapZone zone, double latitude, double longitude) {
        return Cities.coverage(zone, latitude, longitude);
    }

    /**
     * What HiF's map gives where the caller is (the city HiF read from its IP). A caller HiF could not place is
     * {@link Coverage#COVERED} unless HiF has no tiles: the map opens on HiF's own zone.
     */
    static Coverage coverageHere(@Nullable modelMapZone zone) {
        return Cities.coverageHere(zone);
    }

    /** A position on Earth, and not the « 0, 0 » of a device that knows nothing. */
    static boolean onEarth(double latitude, double longitude) {
        return Cities.onEarth(latitude, longitude);
    }
}
