package com.projectt48.T7.api;

import com.projectt48.T6.enums.enumTypeGroup;
import com.projectt48.T6.model.modelCity;
import com.projectt48.T6.model.modelMapZone;
import com.projectt48.T7.internal.net.fakeServer;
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
    public void theCityOfTheAccountIsReadSharedAndStopped() {
        final fakeServer server = new fakeServer()
                .answer("selectMyCity", fakeServer.ok("\"City\":[{\"shared\":false}]"))
                .answer("updateMyCity", fakeServer.ok("\"City\":[{\"shared\":true,\"city\":\"Lyon\",\"country\":\"FR\","
                        + "\"latitude\":45.76,\"longitude\":4.84,\"seenAt\":5,\"known\":true}]"))
                .answer("updateMyCity", fakeServer.ok("\"City\":[{\"shared\":false}]"));

        assertFalse(on(server).myCity("u1").value().isShared());
        final modelCity shared = on(server).shareMyCity("u1", true).value();
        assertTrue(shared.isShared());
        assertTrue(shared.isLocated());
        assertEquals("Lyon", shared.getCity());
        assertTrue(shared.isKnown());
        assertEquals("true", server.requests.get(1).form().get("share"));
        on(server).shareMyCity("u1", false);
        assertEquals("false", server.requests.get(2).form().get("share"));
    }

    @Test
    public void theCityOfAnotherAccountAndOfAGroupAndItsRemoval() {
        final fakeServer server = new fakeServer()
                .answer("selectUserCity", fakeServer.ok("\"City\":[{\"shared\":true,\"known\":false}]"))
                .answer("selectGroupCity", fakeServer.ok("\"City\":[{\"shared\":true,\"city\":\"Paris\",\"known\":false}]"))
                .answer("deleteGroupCity", fakeServer.refused("creator"));

        final modelCity unknown = on(server).userCity("u1", "u2").value();
        assertTrue("shared, but the city is not known yet", unknown.isShared());
        assertFalse(unknown.isLocated());
        assertEquals("u2", server.requests.get(0).form().get("idTarget"));
        assertEquals("Paris", on(server).groupCity("u1", "g1").value().getCity());
        assertEquals(maps.REASON_CREATOR, on(server).removeGroupCity("u2", "g1").reason());
    }

    @Test
    public void aLocationSentInAGroupCarriesThePrecisePositionOnlyWhenChosen() {
        final fakeServer server = new fakeServer()
                .answer("insertMessageLocation", fakeServer.ok("\"MessageLocation\":[{\"idMessage\":\"m1\",\"idUser\":\"u1\","
                        + "\"city\":\"Lyon\",\"country\":\"FR\",\"latitude\":45.76,\"longitude\":4.84,\"fine\":true,"
                        + "\"fineLatitude\":45.7578,\"fineLongitude\":4.832,\"known\":true,\"sentAt\":7}]"))
                .answer("insertMessageLocation", fakeServer.refused(maps.REASON_LOCATED))
                .answer("selectMessageLocation", fakeServer.refused(maps.REASON_NONE));

        final com.projectt48.T6.model.modelMessageLocation sent =
                on(server).sendLocation("u1", "g1", "m1", "md1", 45.7578, 4.832).value();
        assertTrue(sent.isFine());
        assertEquals(45.7578, sent.centreLatitude(), 0);
        assertEquals("Lyon", sent.getCity());
        assertEquals("45.7578", server.requests.get(0).form().get("latitude"));
        assertEquals("md1", server.requests.get(0).form().get("idMedia"));

        assertEquals(maps.REASON_LOCATED, on(server).sendLocation("u1", "g1", "m2", "md2", null, null).reason());
        assertFalse("no position sent when none was chosen", server.requests.get(1).form().containsKey("latitude"));
        assertEquals(maps.REASON_NONE, on(server).messageLocation("u2", "m1").reason());
        assertEquals("m1", server.requests.get(2).form().get("idMessage"));
    }
}
