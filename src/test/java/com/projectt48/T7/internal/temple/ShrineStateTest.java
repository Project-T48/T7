package com.projectt48.T7.internal.temple;

import com.projectt48.T6.enums.enumRefActionGroupSuivi;
import com.projectt48.T6.model.modelExtraGroupUser;
import com.projectt48.T6.model.modelGroup;
import com.projectt48.T6.model.modelKeyGroupUser;
import com.projectt48.T6.model.modelKeyPrivateUser;
import com.projectt48.T6.model.modelRegisteredGroupsWs;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/** What a Shrine's stream holds (T8's InstanceStreamsTest before phase 4). */
public class ShrineStateTest {

    private static modelGroup followed(String idGroup, String idUser, enumRefActionGroupSuivi status) {
        final modelGroup group = new modelGroup();
        group.setIdGroup(idGroup);
        final modelExtraGroupUser info = new modelExtraGroupUser();
        info.setUserAndStatus(idUser, status);
        group.setInfoUser(info);
        return group;
    }

    private static modelKeyGroupUser key(String idGroup, String messageKey) {
        final modelKeyGroupUser key = new modelKeyGroupUser();
        key.setIdGroup(idGroup);
        key.setMessageKey(messageKey);
        return key;
    }

    private static List<String> ids(ShrineState state) {
        return Objects.requireNonNull(state.groups()).stream().map(modelGroup::getIdGroup).toList();
    }

    @Test
    public void onlyAGroupConnectedWithItsKeyCanRelayAText() {
        final ShrineState state = new ShrineState("https://b.exemple.org");
        final modelRegisteredGroupsWs registered = new modelRegisteredGroupsWs();
        registered.setRegisteredGroups(new ArrayList<>(List.of(
                followed("g1", "u-b", enumRefActionGroupSuivi.suivi),
                followed("g2", "u-b", enumRefActionGroupSuivi.request))));
        registered.setModelKeyUserGroup(new ArrayList<>(List.of(key("g1", "k1"), key("g2", "k2"))));

        state.connected("u-b", registered);
        assertNull("no private keys yet: nothing leaves", state.groupKey("g1"));

        state.keys = new modelKeyPrivateUser();
        assertEquals("k1", state.groupKey("g1").getMessageKey());
        assertNull("followed only by a request: not connected", state.groupKey("g2"));
        assertNull(state.groupKey("g3"));

        state.reset();
        assertNull("the stream closed: keys and groups forgotten", state.groupKey("g1"));
        assertTrue(state.connected.isEmpty());
    }

    @Test
    public void theBubblePaneGetsTheGroupsFollowedThereInTheirOrder() {
        final ShrineState state = new ShrineState("https://b.exemple.org");
        assertNull("nothing registered yet: the pane keeps what it shows", state.groups());

        final modelRegisteredGroupsWs registered = new modelRegisteredGroupsWs();
        registered.setRegisteredGroups(new ArrayList<>(List.of(
                followed("g2", "u-b", enumRefActionGroupSuivi.suivi),
                followed("g9", "u-b", enumRefActionGroupSuivi.banned),
                followed("g1", "u-b", enumRefActionGroupSuivi.suivi))));
        state.connected("u-b", registered);
        assertEquals(List.of("g2", "g1"), ids(state));

        // a group followed later comes after them; the same group registered again keeps its place
        final modelRegisteredGroupsWs again = new modelRegisteredGroupsWs();
        again.setRegisteredGroups(new ArrayList<>(List.of(
                followed("g3", "u-b", enumRefActionGroupSuivi.suivi),
                followed("g2", "u-b", enumRefActionGroupSuivi.suivi))));
        state.connected("u-b", again);
        assertEquals(List.of("g2", "g1", "g3"), ids(state));

        // left there: out of the pane, its keys forgotten
        state.groupKeys.put("g1", key("g1", "k1"));
        state.left("g1");
        assertEquals(List.of("g2", "g3"), ids(state));
        assertFalse(state.connected.contains("g1"));
        assertNull(state.groupKeys.get("g1"));

        state.reset();
        assertNull("the stream closed: registered again at its next opening", state.groups());
    }

    @Test
    public void theIdOfAnotherInstanceIsNeverTakenForTheAccount() {
        final ShrineState state = new ShrineState("https://b.exemple.org");
        final modelRegisteredGroupsWs registered = new modelRegisteredGroupsWs();
        registered.setRegisteredGroups(new ArrayList<>(List.of(
                followed("g1", "someone-else", enumRefActionGroupSuivi.suivi))));
        state.connected("u-b", registered);
        assertFalse(state.connected.contains("g1"));
        state.connected(null, registered);
        assertFalse(state.connected.contains("g1"));
    }
}
