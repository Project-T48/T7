package com.projectt48.T7.api;

import com.projectt48.T6.enums.enumTypeGroup;
import com.projectt48.T6.model.modelMapZone;
import com.projectt48.T7.part.fakeServer;
import com.projectt48.T7.records.result;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/** The map as T7 asks for it and reads it (HiF APRES-TESTS.md §1). */
public class mapsTest {

    private static final String BASE = "https://hif.example.org/";

    private static maps on(fakeServer server) {
        return new maps(server.transport(new fakeServer.memory("t", null)), BASE);
    }

    @Test
    public void theStyleIsPutOnThisServerAndOnlyItsMapAddressesCarryTheToken() {
        final maps maps = on(new fakeServer());
        assertEquals("https://hif.example.org/mapStyle", maps.styleUrl());
        assertEquals("{\"tiles\":[\"https://hif.example.org/mapTile?z={z}&x={x}&y={y}\"]}",
                maps.resolveStyle("{\"tiles\":[\"{base}/mapTile?z={z}&x={x}&y={y}\"]}"));

        assertTrue(maps.needsToken("https://hif.example.org/mapTile?z=1&x=0&y=0"));
        assertTrue(maps.needsToken("https://hif.example.org/mapStyle"));
        assertTrue(maps.needsToken("https://hif.example.org/mapFont?stack=Noto&range=0-255"));
        assertFalse("another server", maps.needsToken("https://tiles.example.com/mapTile?z=1"));
        assertFalse("a look-alike host", maps.needsToken("https://hif.example.org.evil.test/mapTile?z=1"));
        assertFalse("another route", maps.needsToken("https://hif.example.org/mapTileX"));
        assertFalse(maps.needsToken(null));
    }

    @Test
    public void theZoneSaysTheCityTheExtentAndTheAttributions() {
        final fakeServer server = new fakeServer().answer("selectMapZone", fakeServer.ok("\"MapZone\":[{\"located\":true,"
                + "\"latitude\":48.86,\"longitude\":2.35,\"city\":\"Paris\",\"country\":\"FR\",\"west\":-5.5,\"south\":41,"
                + "\"east\":10,\"north\":51.5,\"zoneName\":\"France\",\"maxZoom\":15,\"tiles\":true,"
                + "\"attribution\":\"© OpenStreetMap contributors\"}]"));

        final modelMapZone zone = on(server).zone("u1").value();

        assertTrue(zone.isLocated());
        assertEquals("Paris", zone.getCity());
        assertEquals(51.5, zone.getNorth(), 0);
        assertEquals(15, zone.getMaxZoom());
        assertTrue(zone.isTiles());
        assertEquals("u1", server.requests.get(0).form().get("idUser"));
    }

    @Test
    public void aroundMeSendsThePreciseOnlyWhenGivenAndReadsTheGroups() {
        final String answer = "\"AroundCentre\":[{\"latitude\":48.86,\"longitude\":2.35,\"precise\":false,\"radius\":20}],"
                + "\"GroupsAround\":[{\"idGroup\":\"g1\",\"idUser\":\"ana\",\"typeGroup\":\"Protected\",\"name\":\"Paris\","
                + "\"latitude\":48.85,\"longitude\":2.35,\"distance\":1.25,\"reported\":false}]";
        final fakeServer server = new fakeServer().answer("selectGroupsAround", fakeServer.ok(answer))
                .answer("selectGroupsAround", fakeServer.ok(answer))
                .answer("selectGroupsAround", fakeServer.refused(maps.REASON_LOCATED));

        final maps.around byCity = on(server).groupsAround("u1", 20, null, null).value();
        assertFalse(byCity.centre().precise());
        assertEquals(20, byCity.centre().radius());
        assertEquals("g1", byCity.groups().get(0).getIdGroup());
        assertEquals(enumTypeGroup.Protected, byCity.groups().get(0).getTypeGroup());
        assertEquals(1.25, byCity.groups().get(0).getDistance(), 0);
        assertNull("no position sent", server.requests.get(0).form().get("latitude"));
        assertEquals("20", server.requests.get(0).form().get("radius"));

        on(server).groupsAround("u1", 5, 48.8566, 2.3522);
        assertEquals("48.8566", server.requests.get(1).form().get("latitude"));
        assertEquals("2.3522", server.requests.get(1).form().get("longitude"));

        final result<maps.around> unknown = on(server).groupsAround("u1", 20, null, null);
        assertFalse(unknown.successful());
        assertEquals(maps.REASON_LOCATED, unknown.reason());
    }

    @Test
    public void theCreatorPlacesOrRemovesTheirGroup() {
        final fakeServer server = new fakeServer().answer("updateGroupPlace", fakeServer.ok(""))
                .answer("updateGroupPlace", fakeServer.ok(""))
                .answer("updateGroupPlace", fakeServer.refused(maps.REASON_CREATOR));

        assertTrue(on(server).placeGroup("u1", "g1", 48.85, 2.35).successful());
        assertEquals("48.85", server.requests.get(0).form().get("latitude"));
        assertTrue(on(server).removeGroupPlace("u1", "g1").successful());
        assertNull("no position: removed", server.requests.get(1).form().get("latitude"));
        assertEquals(maps.REASON_CREATOR, on(server).placeGroup("u2", "g1", 1, 2).reason());
    }
}
