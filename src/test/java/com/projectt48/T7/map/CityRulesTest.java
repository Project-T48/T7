package com.projectt48.T7.map;

import com.projectt48.T6.model.modelCircleRights;
import com.projectt48.T6.model.modelCity;
import com.projectt48.T6.model.modelMapZone;
import org.junit.Test;

import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** What the localisation shows of a city (HiF CARTE.md §3), and who may use it. Moved from T8 in T7 1.16.0. */
public class CityRulesTest {

    private static modelCity city(boolean shared, String name, String country, boolean known) {
        final modelCity city = new modelCity();
        city.setShared(shared);
        city.setCity(name);
        city.setCountry(country);
        city.setLatitude(45.76);
        city.setLongitude(4.84);
        city.setKnown(known);
        return city;
    }

    private static modelCircleRights rights(boolean complexContent) {
        return new modelCircleRights("c1", 1, false, false, 0, 0, 0, 0, List.of(), Map.of(), complexContent);
    }

    @Test
    public void theNameCarriesTheCountryWhenThereIsOne() {
        assertEquals("Lyon (FR)", CityRules.label(city(true, "Lyon", "FR", true)));
        assertEquals("Lyon", CityRules.label(city(true, "Lyon", "", true)));
        assertEquals("", CityRules.label(city(true, "", "FR", true)));
        assertEquals("", CityRules.label(null));
    }

    @Test
    public void aMiniMapOnlyWhereHiFServesTheZoneAndOffersTheMap() {
        assertTrue(CityRules.drawsMap(city(true, "Lyon", "FR", true), true));
        assertFalse("outside the zones served: the name only", CityRules.drawsMap(city(true, "Lyon", "FR", false), true));
        assertFalse("the map switched off", CityRules.drawsMap(city(true, "Lyon", "FR", true), false));
        assertFalse("not shared", CityRules.drawsMap(city(false, "Lyon", "FR", true), true));
        assertFalse("shared, city still unknown", CityRules.shows(city(true, "", "", false)));
        assertTrue(CityRules.shows(city(true, "Lyon", "FR", false)));
    }

    @Test
    public void aCityAtZeroZeroOrOffTheEarthDrawsNoMap() {
        final modelCity nowhere = city(true, "Lyon", "FR", true);
        nowhere.setLatitude(0);
        nowhere.setLongitude(0);
        assertFalse(CityRules.drawsMap(nowhere, true));
        assertFalse(CityRules.onEarth(91, 4));
        assertFalse(CityRules.onEarth(45, -181));
        assertTrue(CityRules.onEarth(-89.9, 179.9));
    }

    @Test
    public void theCityAsksTheRightOfComplexContents() {
        assertFalse("rights not read yet", CityRules.allowed(null));
        assertFalse(CityRules.allowed(rights(false)));
        assertTrue(CityRules.allowed(rights(true)));
    }

    // ------------------------------------------------------------------ coverage (T7 1.17.0, owner 2026-12-06)

    /** A zone around France: west 4°W, east 9°E, south 41°N, north 51°N. */
    private static modelMapZone france(boolean tiles, boolean located, double latitude, double longitude) {
        final modelMapZone zone = new modelMapZone();
        zone.setWest(-4);
        zone.setEast(9);
        zone.setSouth(41);
        zone.setNorth(51);
        zone.setTiles(tiles);
        zone.setLocated(located);
        zone.setLatitude(latitude);
        zone.setLongitude(longitude);
        return zone;
    }

    @Test
    public void aCityHifDoesNotServeIsSaidUncoveredOnlyWhenTheMapIsOffered() {
        assertTrue(CityRules.uncovered(city(true, "Montréal", "CA", false), true));
        assertFalse("map off: that is said elsewhere", CityRules.uncovered(city(true, "Montréal", "CA", false), false));
        assertFalse("served", CityRules.uncovered(city(true, "Lyon", "FR", true), true));
        assertFalse("not shared", CityRules.uncovered(city(false, "Lyon", "FR", false), true));
        assertFalse(CityRules.uncovered(null, true));
    }

    @Test
    public void aPlaceOutsideTheRectangleIsOutside() {
        final modelMapZone zone = france(true, false, 0, 0);
        assertEquals(CityRules.Coverage.COVERED, CityRules.coverage(zone, 45.76, 4.84));
        assertEquals(CityRules.Coverage.OUTSIDE, CityRules.coverage(zone, 45.50, -73.57));
        assertEquals("no tiles first", CityRules.Coverage.NO_TILES,
                CityRules.coverage(france(false, false, 0, 0), 45.50, -73.57));
        assertEquals("nothing known: HiF decides", CityRules.Coverage.COVERED, CityRules.coverage(null, 45.5, -73.5));
        assertTrue("a zone without rectangle lets through", CityRules.inside(new modelMapZone(), 45.50, -73.57));
    }

    @Test
    public void theCallerIsOutsideWhenItsCityIsOutTheZone() {
        assertEquals(CityRules.Coverage.OUTSIDE, CityRules.coverageHere(france(true, true, 45.50, -73.57)));
        assertEquals(CityRules.Coverage.COVERED, CityRules.coverageHere(france(true, true, 45.76, 4.84)));
        assertEquals("not placed by its IP", CityRules.Coverage.COVERED,
                CityRules.coverageHere(france(true, false, 0, 0)));
        assertEquals(CityRules.Coverage.NO_TILES, CityRules.coverageHere(france(false, true, 45.76, 4.84)));
    }
}
