package com.projectt48.T7.api;

import com.projectt48.T6.enums.enumGroupContent;
import com.projectt48.T6.enums.enumTypeGroup;
import com.projectt48.T7.internal.net.fakeServer;
import org.junit.Test;

import java.util.EnumSet;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** The content restriction a group is created with (HiF APRES-TESTS.md §3). */
public class groupContentTest {

    private static fakeServer created() {
        return new fakeServer().answer("insertGroup", fakeServer.ok("\"Code_Return\":[{\"reussite\":\"ok\"}]"));
    }

    @Test
    public void theForbiddenKindsTravelInTheOrderOfTheEnum() {
        final fakeServer server = created();
        final groups groups = new groups(server.transport(new fakeServer.memory("t", null)));

        assertTrue(groups.create("g1", "u1", "Name", "Description", enumTypeGroup.Public, null, "a", 1L,
                EnumSet.of(enumGroupContent.link, enumGroupContent.video)).successful());

        assertEquals("video,link", server.requests.get(0).form().get("forbiddenContent"));
    }

    @Test
    public void aGroupThatForbidsNothingSendsNoRestriction() {
        final fakeServer server = created()
                .answer("insertGroup", fakeServer.ok("\"Code_Return\":[{\"reussite\":\"ok\"}]"));
        final groups groups = new groups(server.transport(new fakeServer.memory("t", null)));

        groups.create("g1", "u1", "Name", "Description", enumTypeGroup.Public, null, "a", 1L, Set.of());
        groups.create("g2", "u1", "Name 2", "Description", enumTypeGroup.Public, null, "a", 1L);

        assertFalse(server.requests.get(0).form().containsKey("forbiddenContent"));
        assertFalse(server.requests.get(1).form().containsKey("forbiddenContent"));
    }
}
