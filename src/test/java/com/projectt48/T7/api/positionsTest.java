package com.projectt48.T7.api;

import com.projectt48.T6.enums.enumPositionSharing;
import com.projectt48.T6.model.modelSharedPosition;
import com.projectt48.T7.part.fakeServer;
import com.projectt48.T7.records.result;
import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** The positions shared in a group, as T7 sends and reads them (HiF APRES-TESTS.md §1, beta-33). */
public class positionsTest {

    private static final String ROW = "{\"idGroup\":\"g1\",\"idUser\":\"ana\",\"latitude\":48.85,\"longitude\":2.35,"
            + "\"accuracy\":12.5,\"at\":1000,\"until\":901000,\"mode\":\"minutes15\",\"stopped\":false}";

    private static positions on(fakeServer server) {
        return new positions(server.transport(new fakeServer.memory("t", null)));
    }

    @Test
    public void aShareSendsThePlaceAndTheModeAndGivesTheEnd() {
        final fakeServer server = new fakeServer().answer("insertSharedPosition", fakeServer.ok("\"SharedPosition\":[" + ROW + "]"));
        final result<modelSharedPosition> kept = on(server).share("ana", "g1", 48.85, 2.35, 12.5f,
                enumPositionSharing.minutes15);
        assertTrue(kept.successful());
        assertEquals(901_000L, kept.value().until());
        final java.util.Map<String, String> form = server.requests.get(0).form();
        assertEquals("g1", form.get("idGroup"));
        assertEquals("48.85", form.get("latitude"));
        assertEquals("minutes15", form.get("mode"));
    }

    @Test
    public void theGroupPositionsAreRead() {
        final fakeServer server = new fakeServer().answer("selectSharedPositions", fakeServer.ok("\"SharedPosition\":[" + ROW + "]"));
        final result<List<modelSharedPosition>> shown = on(server).ofGroup("bob", "g1");
        assertTrue(shown.successful());
        assertEquals(1, shown.value().size());
        assertEquals("ana", shown.value().get(0).idUser());
        assertEquals(12.5f, shown.value().get(0).accuracy(), 0f);
    }

    @Test
    public void aRefusalSaysWhy() {
        final fakeServer server = new fakeServer().answer("insertSharedPosition", fakeServer.refused(positions.REASON_DISABLED));
        final result<modelSharedPosition> refused = on(server).share("ana", "g1", 48.85, 2.35, 0f, enumPositionSharing.once);
        assertFalse(refused.successful());
        assertEquals(positions.REASON_DISABLED, refused.reason());
        final fakeServer stopped = new fakeServer().answer("deleteSharedPosition", fakeServer.ok("\"x\":[]"));
        assertTrue(on(stopped).stop("ana", "g1").successful());
    }
}
