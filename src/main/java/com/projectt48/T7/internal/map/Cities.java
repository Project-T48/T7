package com.projectt48.T7.internal.map;

import com.projectt48.T6.model.modelCircleRights;
import com.projectt48.T6.model.modelCity;
import com.projectt48.T7.map.CityRules;
import org.jspecify.annotations.Nullable;

/** The rules of {@link CityRules}: T8 {@code map.CityRules} and {@code MapRules.onEarth} before T7 1.16.0. */
public final class Cities {

    private Cities() {
    }

    /** See {@link CityRules#label}. */
    public static String label(@Nullable modelCity city) {
        if (city == null || !city.isLocated()) return "";
        final String country = city.getCountry() == null ? "" : city.getCountry().strip();
        return country.isEmpty() ? city.getCity() : city.getCity() + " (" + country + ")";
    }

    /** See {@link CityRules#shows}. */
    public static boolean shows(@Nullable modelCity city) {
        return city != null && city.isShared() && city.isLocated();
    }

    /** See {@link CityRules#drawsMap}. */
    public static boolean drawsMap(@Nullable modelCity city, boolean mapOffered) {
        return mapOffered && shows(city) && city.isKnown() && onEarth(city.getLatitude(), city.getLongitude());
    }

    /** See {@link CityRules#allowed}. */
    public static boolean allowed(@Nullable modelCircleRights rights) {
        return rights != null && rights.complexContent();
    }

    /** See {@link CityRules#onEarth}. */
    public static boolean onEarth(double latitude, double longitude) {
        return latitude >= -90 && latitude <= 90 && longitude >= -180 && longitude <= 180
                && !(latitude == 0 && longitude == 0);
    }
}
