package com.projectt48.T7.map;

import com.projectt48.T6.model.modelCircleRights;
import com.projectt48.T6.model.modelCity;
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
}
