package com.projectt48.T7.api;

import com.projectt48.T6.enums.enumGroupExclusion;
import com.projectt48.T6.enums.enumRefActionGroupSuivi;
import com.projectt48.T6.model.modelGroupExclusion;
import com.projectt48.T7.internal.net.fakeServer;
import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** The history of the bans, and why someone was banned (HiF BANNISSEMENTS.md). */
public class exclusionsTest {

    @Test
    public void theHistoryIsReadPageByPageAndAnUnknownKindIsLeftOut() {
        final String line = "{\"idExclusion\":7,\"idGroup\":\"g1\",\"groupName\":\"Vélo\",\"idUser\":\"bob\",\"userName\":\"Bob\","
                + "\"idActor\":\"mona\",\"actorName\":\"Mona\",\"moderation\":true,\"kind\":\"banned\",\"reason\":\"insultes\",\"at\":5}";
        final fakeServer server = new fakeServer()
                .answer("selectGroupExclusions", fakeServer.ok("\"GroupExclusion\":[" + line + ","
                        + line.replace("banned", "later") + "]"))
                .answer("selectGroupExclusions", fakeServer.ok("\"GroupExclusion\":[]"))
                .answer("selectGroupExclusions", fakeServer.refused("sql"));
        final groups groups = new groups(server.transport(new fakeServer.memory("t", null)));

        final List<modelGroupExclusion> mine = groups.exclusions("bob", 0).value();
        assertEquals(1, mine.size());
        assertEquals(enumGroupExclusion.banned, mine.get(0).kind());
        assertEquals("Mona", mine.get(0).actorName());
        assertEquals("insultes", mine.get(0).reason());
        assertTrue(mine.get(0).moderation());
        assertEquals("mine", server.requests.get(0).form().get("scope"));
        assertEquals("0", server.requests.get(0).form().get("before"));

        assertTrue(groups.exclusionsInOwnGroups("ana", 7).value().isEmpty());
        assertEquals("groups", server.requests.get(1).form().get("scope"));
        assertEquals("7", server.requests.get(1).form().get("before"));

        assertFalse(groups.exclusions("bob", 0).successful());
    }

    @Test
    public void aReasonIsOnlySentWhenThereIsOne() {
        final fakeServer server = new fakeServer();
        for (int i = 0; i < 3; i++) {
            server.answer("insertOrUpdateGroupSuivi", fakeServer.ok("\"Code_Return\":[{\"reussite\":\"ok\"}]"));
        }
        final groups groups = new groups(server.transport(new fakeServer.memory("t", null)));

        groups.membershipAction("g1", "bob", "ana", enumRefActionGroupSuivi.banned, 1, " insultes ");
        groups.membershipAction("g1", "bob", "ana", enumRefActionGroupSuivi.banned, 1, "  ");
        groups.membershipAction("g1", "bob", "ana", enumRefActionGroupSuivi.banned, 1);

        assertEquals("insultes", server.requests.get(0).form().get("reason"));
        assertFalse(server.requests.get(1).form().containsKey("reason"));
        assertFalse(server.requests.get(2).form().containsKey("reason"));
    }
}
