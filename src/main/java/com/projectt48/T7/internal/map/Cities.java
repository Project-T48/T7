package com.projectt48.T7.internal.map;

import com.projectt48.T6.model.modelCircleRights;
import com.projectt48.T6.model.modelCity;
import com.projectt48.T6.model.modelMapZone;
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

    /** See {@link CityRules#uncovered}. */
    public static boolean uncovered(@Nullable modelCity city, boolean mapOffered) {
        return mapOffered && shows(city) && !city.isKnown();
    }

    /** See {@link CityRules#inside}. */
    public static boolean inside(@Nullable modelMapZone zone, double latitude, double longitude) {
        if (zone == null) return true;
        if (zone.getWest() == 0 && zone.getSouth() == 0 && zone.getEast() == 0 && zone.getNorth() == 0) return true;
        return latitude >= zone.getSouth() && latitude <= zone.getNorth() && longitude >= zone.getWest()
                && longitude <= zone.getEast();
    }

    /** See {@link CityRules#coverage}. */
    public static CityRules.Coverage coverage(@Nullable modelMapZone zone, double latitude, double longitude) {
        if (zone == null) return CityRules.Coverage.COVERED;
        if (!zone.isTiles()) return CityRules.Coverage.NO_TILES;
        if (onEarth(latitude, longitude) && !inside(zone, latitude, longitude)) return CityRules.Coverage.OUTSIDE;
        return CityRules.Coverage.COVERED;
    }

    /** See {@link CityRules#coverageHere}. */
    public static CityRules.Coverage coverageHere(@Nullable modelMapZone zone) {
        if (zone == null) return CityRules.Coverage.COVERED;
        if (!zone.isTiles()) return CityRules.Coverage.NO_TILES;
        if (!zone.isLocated()) return CityRules.Coverage.COVERED;
        return coverage(zone, zone.getLatitude(), zone.getLongitude());
    }

    /** See {@link CityRules#onEarth}. */
    public static boolean onEarth(double latitude, double longitude) {
        return latitude >= -90 && latitude <= 90 && longitude >= -180 && longitude <= 180
                && !(latitude == 0 && longitude == 0);
    }
}
