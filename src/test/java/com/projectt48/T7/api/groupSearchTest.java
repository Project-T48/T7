package com.projectt48.T7.api;

import com.projectt48.T6.enums.enumGroupContent;
import com.projectt48.T6.enums.enumTypeGroup;
import com.projectt48.T6.model.modelGroup;
import com.projectt48.T7.part.fakeServer;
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
    public void aRefusalKeepsItsReason() {
        final fakeServer server = new fakeServer().answer("searchGroups", fakeServer.refused("var"));
        final groups groups = new groups(server.transport(new fakeServer.memory("t", null)));

        final result<List<modelGroup>> found = groups.search("u1", "");

        assertFalse(found.successful());
        assertEquals("var", found.reason());
    }
}
