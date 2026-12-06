package com.projectt48.T7.api;

import com.projectt48.T6.model.modelMessageGroup;
import com.projectt48.T7.internal.net.fakeServer;
import com.projectt48.T7.records.messagePage;
import com.projectt48.T7.records.result;
import org.junit.Test;

import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/** The messages of a group, page by page (owner, 2026-12-06: « une vraie pagination »; HiF 2.0.0-beta-97). */
public class messagePageTest {

    private static final String TWO = "\"MessageGroup\":[{\"idMessage\":\"m9\",\"idUser\":\"ana\",\"message\":\"a\","
            + "\"date\":\"9000\"},{\"idMessage\":\"m10\",\"idUser\":\"ben\",\"message\":\"b\",\"date\":\"10000\"}]";

    private static messages on(fakeServer server) {
        return new messages(server.transport(new fakeServer.memory("t", null)));
    }

    private static modelMessageGroup held(String id, long date) {
        final modelMessageGroup message = new modelMessageGroup();
        message.setIdMessage(id);
        message.setDate(date);
        return message;
    }

    @Test
    public void theLatestPageAsksALimitAndSaysWhetherOlderOnesAreLeft() {
        final fakeServer server = new fakeServer().answer("selectMessageOneGroup",
                fakeServer.ok(TWO + ",\"HasMore\":true"));

        final result<messagePage> page = on(server).latest("g1", 45);

        assertTrue(page.successful());
        assertEquals("g1", server.requests.get(0).form().get("idGroup"));
        assertEquals("45", server.requests.get(0).form().get("limit"));
        assertNull(server.requests.get(0).form().get("before"));
        assertEquals(2, page.value().messages().size());
        assertEquals("m9", page.value().messages().get(0).getIdMessage());
        assertEquals("g1", page.value().messages().get(1).getIdGroup());
        assertEquals(10000L, page.value().messages().get(1).getDate());
        assertTrue(page.value().more());
    }

    @Test
    public void anOlderPageStartsBeforeTheOldestHeldMessageAndItsDate() {
        final fakeServer server = new fakeServer().answer("selectMessageOneGroup",
                fakeServer.ok(TWO + ",\"HasMore\":false"));

        final messagePage page = on(server).before("g1", held("m11", 11000L), 20).value();

        assertEquals("20", server.requests.get(0).form().get("limit"));
        assertEquals("m11", server.requests.get(0).form().get("before"));
        assertEquals("11000", server.requests.get(0).form().get("beforeDate"));
        assertEquals(2, page.messages().size());
        assertFalse(page.more());
    }

    @Test
    public void aPageSizeIsBroughtBackIntoTheBoundsOfHiF() {
        final fakeServer server = new fakeServer().answer("selectMessageOneGroup", fakeServer.ok(TWO))
                .answer("selectMessageOneGroup", fakeServer.ok(TWO));

        on(server).latest("g1", 0);
        on(server).latest("g1", 100_000);

        assertEquals("1", server.requests.get(0).form().get("limit"));
        assertEquals(String.valueOf(messages.MAX_PAGE), server.requests.get(1).form().get("limit"));
    }

    @Test
    public void anOlderHiFGivesTheWholeHistoryAndNeverSaysMore() {
        // before 2.0.0-beta-97, HiF reads no limit and writes no HasMore
        final fakeServer server = new fakeServer().answer("selectMessageOneGroup", fakeServer.ok(TWO));

        final messagePage page = on(server).latest("g1", 1).value();

        assertEquals(2, page.messages().size());
        assertFalse(page.more());
    }

    @Test
    public void aMessageWithNeitherIdNorDateCannotPlaceAPage() {
        final fakeServer server = new fakeServer().answer("selectMessageOneGroup", fakeServer.ok(TWO));

        final result<messagePage> page = on(server).before("g1", held(null, 0L), 20);

        assertFalse(page.successful());
        assertEquals(messages.REASON_UNKNOWN_CURSOR, page.reason());
        assertEquals(0, server.count("selectMessageOneGroup"));
    }

    @Test
    public void aCursorHiFDoesNotKnowKeepsItsReason() {
        final fakeServer server = new fakeServer().answer("selectMessageOneGroup",
                fakeServer.refused(messages.REASON_UNKNOWN_CURSOR));

        final result<messagePage> page = on(server).before("g1", held("gone", 0L), 20);

        assertFalse(page.successful());
        assertEquals(messages.REASON_UNKNOWN_CURSOR, page.reason());
        assertNull(server.requests.get(0).form().get("beforeDate"));
    }

    @Test
    public void severalGroupsGiveOnePageEachAndTheGroupsWithMore() {
        final fakeServer server = new fakeServer().answer("selectMessageMultipleGroup", fakeServer.ok(
                "\"MessageGroup\":[{\"GroupIdg1\":[{\"idMessage\":\"a1\",\"idUser\":\"ana\",\"date\":\"1\"}],"
                        + "\"GroupIdg2\":[{\"idMessage\":\"b1\",\"idUser\":\"ben\",\"date\":\"2\"}]}],"
                        + "\"HasMore\":[\"g2\"]"));

        final Map<String, messagePage> pages = on(server).latestOfGroups(List.of("g1", "g2"), 30).value();

        assertEquals("g1,g2", server.requests.get(0).form().get("idGroups"));
        assertEquals("30", server.requests.get(0).form().get("limit"));
        assertEquals(List.of("g1", "g2"), List.copyOf(pages.keySet()));
        assertFalse(pages.get("g1").more());
        assertTrue(pages.get("g2").more());
        assertEquals("g2", pages.get("g2").messages().get(0).getIdGroup());
    }

    @Test
    public void theWholeHistoryIsStillReadAsBefore() {
        final fakeServer server = new fakeServer().answer("selectMessageOneGroup", fakeServer.ok(TWO));

        final List<modelMessageGroup> all = on(server).ofGroup("g1").value();

        assertEquals(2, all.size());
        assertNull(server.requests.get(0).form().get("limit"));
    }
}
