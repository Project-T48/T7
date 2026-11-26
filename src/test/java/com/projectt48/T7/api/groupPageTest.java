package com.projectt48.T7.api;

import com.projectt48.T6.enums.enumTypeGroup;
import com.projectt48.T7.internal.net.fakeServer;
import com.projectt48.T7.records.groupsPage;
import com.projectt48.T7.records.result;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** Every group of a type, page by page (HiF selectGroupPage; defect D14 of the tests of 2026-11-25). */
public class groupPageTest {

    @Test
    public void aPageSaysWhereTheNextStarts() {
        final fakeServer server = new fakeServer().answer("selectGroupPage", fakeServer.ok("\"NameGroup\":["
                + "{\"idGroup\":\"g1\",\"idUser\":\"ana\",\"name\":\"Vélo\",\"typeGroup\":\"Public\","
                + "\"infoUser\":{\"nbUser\":3}},"
                + "{\"idGroup\":\"g2\",\"idUser\":\"ben\",\"name\":\"Neuf\",\"typeGroup\":\"Public\","
                + "\"infoUser\":{\"nbUser\":0}}],"
                + "\"GroupPage\":[{\"next\":22,\"more\":true}]"));
        final groups groups = new groups(server.transport(new fakeServer.memory("t", null)));

        final result<groupsPage> page = groups.page(enumTypeGroup.Public, 20, 2);

        assertTrue(page.successful());
        assertEquals("Public", server.requests.get(0).form().get("typeGroup"));
        assertEquals("20", server.requests.get(0).form().get("from"));
        assertEquals("2", server.requests.get(0).form().get("count"));
        assertEquals(2, page.value().groups().size());
        assertEquals("g2", page.value().groups().get(1).getIdGroup());
        assertEquals(22, page.value().next());
        assertTrue(page.value().more());
    }

    @Test
    public void theLastPageSaysThereIsNoMore() {
        final fakeServer server = new fakeServer().answer("selectGroupPage", fakeServer.ok("\"NameGroup\":[],"
                + "\"GroupPage\":[{\"next\":40,\"more\":false}]"));
        final groups groups = new groups(server.transport(new fakeServer.memory("t", null)));

        final groupsPage page = groups.page(enumTypeGroup.Private, 40, 20).value();

        assertEquals(0, page.groups().size());
        assertEquals(40, page.next());
        assertFalse(page.more());
    }

    @Test
    public void aRefusalKeepsItsReason() {
        final fakeServer server = new fakeServer().answer("selectGroupPage", fakeServer.refused("var"));
        final groups groups = new groups(server.transport(new fakeServer.memory("t", null)));

        final result<groupsPage> page = groups.page(enumTypeGroup.Protected, 0, 20);

        assertFalse(page.successful());
        assertEquals("var", page.reason());
    }
}
