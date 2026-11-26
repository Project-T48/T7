package com.projectt48.T7.api;

import com.projectt48.T6.enums.enumGroupContent;
import com.projectt48.T6.enums.enumTypeGroup;
import com.projectt48.T6.model.modelGroup;
import com.projectt48.T7.internal.net.fakeServer;
import com.projectt48.T7.records.result;
import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** The search of groups (HiF APRES-TESTS.md §8). */
public class groupSearchTest {

    @Test
    public void theGroupsFoundAreReadInTheServersOrder() {
        final fakeServer server = new fakeServer().answer("searchGroups", fakeServer.ok("\"NameGroup\":["
                + "{\"idGroup\":\"g2\",\"idUser\":\"ben\",\"name\":\"Paris la nuit\",\"typeGroup\":\"Public\","
                + "\"descriptif\":\"d\",\"background\":\"b\",\"date\":5,\"tags\":[\"nuit\"],"
                + "\"forbiddenContent\":[\"video\"],\"infoUser\":{\"nbUser\":10}},"
                + "{\"idGroup\":\"g4\",\"idUser\":\"cleo\",\"name\":\"Paris secret\",\"typeGroup\":\"Private\","
                + "\"descriptif\":\"\",\"background\":\"\",\"date\":0,\"tags\":[],\"forbiddenContent\":[]}]"));
        final groups groups = new groups(server.transport(new fakeServer.memory("t", null)));

        final result<List<modelGroup>> found = groups.search("u1", "paris");

        assertTrue(found.successful());
        assertEquals("u1", server.requests.get(0).form().get("idUser"));
        assertEquals("paris", server.requests.get(0).form().get("query"));
        final List<modelGroup> list = found.value();
        assertEquals(2, list.size());
        assertEquals("g2", list.get(0).getIdGroup());
        assertEquals(10, list.get(0).getInfoUser().getNbUser());
        assertFalse(list.get(0).allows(enumGroupContent.video));
        assertEquals(enumTypeGroup.Private, list.get(1).getTypeGroup());
        assertEquals(0, list.get(1).getInfoUser().getNbUser());
    }

    @Test
    public void theAdvancedSearchSendsTheCityAndReadsTheCityOfEachGroup() {
        final fakeServer server = new fakeServer()
                .answer("searchGroups", fakeServer.ok("\"NameGroup\":[{\"idGroup\":\"g1\",\"idUser\":\"ana\","
                        + "\"name\":\"Vélo\",\"typeGroup\":\"Public\",\"city\":{\"city\":\"Lyon\",\"country\":\"FR\","
                        + "\"latitude\":45.76,\"longitude\":4.84,\"known\":true}}]"))
                .answer("selectGroupCities", fakeServer.ok("\"GroupCity\":[{\"city\":\"Lyon\",\"country\":\"FR\","
                        + "\"latitude\":45.76,\"longitude\":4.84,\"known\":true,\"groups\":3}]"))
                .answer("insertGroup", fakeServer.ok("\"Code_Return\":[{\"reussite\":\"ok\"}]"))
                .answer("insertGroup", fakeServer.ok("\"Code_Return\":[{\"reussite\":\"ok\"}]"));
        final groups groups = new groups(server.transport(new fakeServer.memory("t", null)));

        final List<modelGroup> found = groups.search("u1", null, groups.CITY_MINE, null).value();
        assertEquals("mine", server.requests.get(0).form().get("city"));
        assertFalse("no query sent", server.requests.get(0).form().containsKey("query"));
        assertEquals("Lyon", found.get(0).getCity().getCity());
        assertTrue(found.get(0).getCity().isKnown());

        assertEquals(3, groups.cities("u1").value().get(0).getGroups());

        groups.create("g9", "u1", "n", "d", enumTypeGroup.Public, "i", "t", 1L, java.util.Set.of(), true);
        assertEquals("true", server.requests.get(2).form().get("shareCity"));
        groups.create("g8", "u1", "n", "d", enumTypeGroup.Public, "i", "t", 1L, java.util.Set.of(), false);
        assertFalse("off by default: nothing sent", server.requests.get(3).form().containsKey("shareCity"));
    }

    @Test
    public void aRefusalKeepsItsReason() {
        final fakeServer server = new fakeServer().answer("searchGroups", fakeServer.refused("var"));
        final groups groups = new groups(server.transport(new fakeServer.memory("t", null)));

        final result<List<modelGroup>> found = groups.search("u1", "");

        assertFalse(found.successful());
        assertEquals("var", found.reason());
    }
}
