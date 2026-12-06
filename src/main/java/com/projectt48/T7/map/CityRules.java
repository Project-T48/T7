package com.projectt48.T7.map;

import com.projectt48.T6.model.modelCircleRights;
import com.projectt48.T6.model.modelCity;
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

    /** A position on Earth, and not the « 0, 0 » of a device that knows nothing. */
    static boolean onEarth(double latitude, double longitude) {
        return Cities.onEarth(latitude, longitude);
    }
}
