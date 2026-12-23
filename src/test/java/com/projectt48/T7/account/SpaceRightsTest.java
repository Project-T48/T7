package com.projectt48.T7.account;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import com.projectt48.T6.model.modelCircleRights;
import com.projectt48.T6.model.modelGroup;

import org.junit.Test;

import java.util.List;
import java.util.Map;

/** In its own personal space an account has the rights of the Masters (owner, 2026-12-23). */
public class SpaceRightsTest {

    private static modelCircleRights rights(long time, modelCircleRights space) {
        return new modelCircleRights("c", 1, false, false, time, 5, 1, 10, List.of(), Map.of(), space == null, 0, space);
    }

    private static modelGroup space(String owner) {
        final modelGroup group = new modelGroup();
        group.setSpaceOf(owner);
        return group;
    }

    @Test
    public void onlyItsOwnSpaceGivesTheRightsOfTheMasters() {
        final modelCircleRights masters = rights(48, null);
        final modelCircleRights mine = rights(2, masters);
        assertSame(masters, SpaceRights.in(mine, "bob", space("bob")));
        assertSame("a member keeps its circle", mine, SpaceRights.in(mine, "bob", space("eve")));
        assertSame(mine, SpaceRights.in(mine, "bob", new modelGroup()));
        assertSame(mine, SpaceRights.in(mine, "bob", null));
        assertNull(SpaceRights.in(null, "bob", space("bob")));
        final modelCircleRights older = rights(2, null);
        assertSame("an older HiF", older, SpaceRights.in(older, "bob", space("bob")));
    }

    @Test
    public void theMessagesOfAnOwnerLastAsLongAsThoseOfTheMasters() {
        final modelCircleRights mine = rights(2, rights(48, null));
        assertEquals("the owner, whoever reads", 48, SpaceRights.timeDisplayIn(mine, "eve", space("eve"), 3));
        assertEquals("a member", 3, SpaceRights.timeDisplayIn(mine, "bob", space("eve"), 3));
        assertEquals(3, SpaceRights.timeDisplayIn(null, "eve", space("eve"), 3));
    }
}
