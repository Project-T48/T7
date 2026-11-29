package com.projectt48.T7.internal.temple;

import com.projectt48.T6.enums.enumRefActionGroupSuivi;
import com.projectt48.T6.enums.enumWs;
import com.projectt48.T6.model.modelDeletedWs;
import com.projectt48.T6.model.modelExtraGroupUser;
import com.projectt48.T6.model.modelGroup;
import com.projectt48.T6.model.modelKeyGroupUser;
import com.projectt48.T6.model.modelMessageGroup;
import com.projectt48.T6.model.modelRegisteredGroupsWs;
import com.projectt48.T6.model.modelRemovedUserForGroupWs;
import com.projectt48.T7.api.clientT7;
import com.projectt48.T7.api.maintenance;
import com.projectt48.T7.api.obsolete;
import com.projectt48.T7.temple.TempleListener;
import com.projectt48.T7.temple.TempleSession;
import com.projectt48.T7.temple.Temples;
import com.projectt48.T7.testkit.FakeClock;
import com.projectt48.T7.testkit.RecordingJournal;
import org.jspecify.annotations.Nullable;
import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * The Shrines' streams on the Sanctuary's session (HiF T8-VERS-T7.md, phase 4): what T8's {@code InstanceStreams} did,
 * the opening, the keys, the groups connected, the ends tried again after 60 s, the final ones, the stop.
 */
public class TempleRegistryTest {

    private static final String B = "https://b.exemple.org";
    private static final String C = "https://c.exemple.org";

    private final FakeClock clock = new FakeClock(1_000_000L);
    private final RecordingJournal journal = new RecordingJournal();
    private final Map<String, TempleFakes.Wire> wires = new HashMap<>();
    private final Set<String> otherServer = new HashSet<>();
    private final Set<String> visited = new HashSet<>(Set.of(B, C));
    private final List<String> events = new ArrayList<>();
    private ShrineHost host;
    private TempleRegistry temples;

    /** A host that answers what the scenario sets and records what it is told. */
    static final class ShrineHost implements Temples.Host {
        final List<String> calls = new ArrayList<>();
        final List<String> wanted = new ArrayList<>(List.of(B));
        final Map<String, String> refusals = new HashMap<>();
        final Map<String, String> accounts = new HashMap<>(Map.of(B, "u-b", C, "u-c"));

        @Override
        public @Nullable clientT7 client(String server) {
            return null;
        }

        @Override
        public @Nullable String ensureOpen(String server) {
            calls.add("ensureOpen " + server);
            return refusals.get(server);
        }

        @Override
        public @Nullable String account(String server) {
            return accounts.get(server);
        }

        @Override
        public String version() {
            return "200-9";
        }

        @Override
        public List<String> wanted() {
            return wanted;
        }

        @Override
        public boolean finalRefusal(@Nullable String reason) {
            return "wrongServer".equals(reason);
        }

        @Override
        public void sessionLost(String server) {
            calls.add("sessionLost " + server);
        }

        @Override
        public void keysArrived(String server, boolean renewal) {
            calls.add("keysArrived " + server + " " + renewal);
        }
    }

    @Before
    public void setUp() {
        host = new ShrineHost();
        temples = new TempleRegistry(host, server -> new TempleListener() {
            @Override
            public void onRegisteredGroups(modelRegisteredGroupsWs registered) {
                events.add("registered " + server);
            }

            @Override
            public void onGroupDeleted(modelDeletedWs deleted) {
                events.add("groupDeleted " + server + " " + deleted.getIdGroup());
            }
        }, Runnable::run, Runnable::run, clock, journal,
                server -> wires.computeIfAbsent(server, id -> new TempleFakes.Wire()),
                otherServer::contains, visited::contains);
    }

    private TempleFakes.Wire wire(String server) {
        return wires.get(server);
    }

    /** Opens B's stream and gives it its keys. */
    private void openB() {
        temples.sync("d-1");
        wire(B).last().onOpen();
        wire(B).transportOpen = true;
        wire(B).last().onPrivateKey(TempleFakes.keys());
    }

    private static modelGroup group(String idGroup, String idUser, enumRefActionGroupSuivi status) {
        final modelGroup group = new modelGroup();
        group.setIdGroup(idGroup);
        group.setName("nom " + idGroup);
        final modelExtraGroupUser info = new modelExtraGroupUser();
        info.setUserAndStatus(idUser, status);
        group.setInfoUser(info);
        return group;
    }

    private static modelKeyGroupUser key(String idGroup) {
        final modelKeyGroupUser key = new modelKeyGroupUser();
        key.setIdGroup(idGroup);
        key.setMessageKey("k-" + idGroup);
        return key;
    }

    private static modelRegisteredGroupsWs registered(modelGroup... groups) {
        final modelRegisteredGroupsWs registered = new modelRegisteredGroupsWs();
        registered.setRegisteredGroups(new ArrayList<>(List.of(groups)));
        final ArrayList<modelKeyGroupUser> keys = new ArrayList<>();
        for (modelGroup group : groups) keys.add(key(group.getIdGroup()));
        registered.setModelKeyUserGroup(keys);
        return registered;
    }

    @Test
    public void nothingOpensBeforeTheDeviceIsKnownThenTheWantedShrinesOpen() {
        temples.sync(null);
        assertTrue(wires.isEmpty());
        assertFalse(temples.live(B));

        temples.sync("d-1");
        assertTrue(temples.live(B));
        assertTrue(temples.live("HTTPS://B.exemple.org/"));
        assertEquals(List.of("connect u-b d-1 200-9"), wire(B).sent);
        assertNull("C is not wanted", wire(C));
    }

    @Test
    public void aShrineNoLongerWantedIsStoppedAndANewOneOpens() {
        temples.sync("d-1");
        host.wanted.clear();
        host.wanted.add(C);
        temples.sync(null);
        assertFalse(temples.live(B));
        assertEquals(1, wire(B).closes);
        assertTrue(temples.live(C));
        assertEquals(List.of("connect u-c d-1 200-9"), wire(C).sent);
    }

    @Test
    public void aShrineNeverVisitedGetsNoStream() {
        visited.remove(B);
        temples.sync("d-1");
        assertFalse(temples.live(B));
        assertNull(wire(B));
    }

    @Test
    public void aSessionRefusedForNowIsTriedAgainAfterAMinuteAFinalOneNever() {
        host.refusals.put(B, "unreachable");
        temples.sync("d-1");
        assertTrue("still wanted: tried again", temples.live(B));
        assertNull(wire(B).connections.isEmpty() ? null : "connected");
        host.refusals.remove(B);
        clock.advance(Temples.RETRY_MS - 1);
        assertTrue(wire(B).connections.isEmpty());
        clock.advance(1);
        assertEquals(1, wire(B).connections.size());

        host.wanted.add(C);
        host.refusals.put(C, "wrongServer");
        temples.sync(null);
        assertFalse("a final refusal: no stream", temples.live(C));
        clock.advance(Temples.RETRY_MS);
        assertEquals(List.of("ensureOpen " + B, "ensureOpen " + B, "ensureOpen " + C), host.calls);
    }

    @Test
    public void theKeysOpenTheShrineAndARenewalKeepsItsGroups() {
        openB();
        assertTrue(temples.isOpen(B));
        assertEquals(List.of(B), temples.servers());
        assertNotNull(temples.keys(B));
        assertEquals(List.of("ensureOpen " + B, "keysArrived " + B + " false"), host.calls);

        wire(B).last().onRegisteredGroups(registered(group("g1", "u-b", enumRefActionGroupSuivi.suivi)));
        wire(B).last().onPrivateKey(TempleFakes.keys());
        assertEquals("keysArrived " + B + " true", host.calls.get(host.calls.size() - 1));
        assertTrue("a renewal keeps the groups connected", temples.follows(B, "g1"));
    }

    @Test
    public void onlyTheGroupsTheAccountFollowsThereAreConnectedInTheirOrder() {
        openB();
        assertNull("nothing registered yet", temples.groups(B));
        wire(B).last().onRegisteredGroups(registered(group("g2", "u-b", enumRefActionGroupSuivi.suivi),
                group("g9", "u-b", enumRefActionGroupSuivi.banned), group("g7", "u-other", enumRefActionGroupSuivi.suivi),
                group("g1", "u-b", enumRefActionGroupSuivi.suivi)));
        assertEquals(List.of("registered " + B), events);
        assertEquals(List.of("g2", "g1"), temples.groups(B).stream().map(modelGroup::getIdGroup).toList());
        assertTrue(temples.follows(B, "g2"));
        assertFalse("banned there", temples.follows(B, "g9"));
        assertFalse("the id of another account there", temples.follows(B, "g7"));
        assertEquals("k-g1", temples.groupKey(B, "g1").getMessageKey());
        assertNull(temples.groupKey(B, "g9"));
        assertFalse(temples.follows(C, "g2"));
    }

    @Test
    public void theAccountsOwnDepartureAndADeletedGroupLeaveTheShrine() {
        openB();
        wire(B).last().onRegisteredGroups(registered(group("g1", "u-b", enumRefActionGroupSuivi.suivi),
                group("g2", "u-b", enumRefActionGroupSuivi.suivi), group("g3", "u-b", enumRefActionGroupSuivi.suivi)));

        final modelRemovedUserForGroupWs theirs = new modelRemovedUserForGroupWs();
        theirs.setIdUser("u-other");
        theirs.setGroupsRemoved(new HashMap<>(Map.of("g1", new modelExtraGroupUser())));
        wire(B).last().onUserRemoved(theirs);
        assertTrue("someone else left: the group stays", temples.follows(B, "g1"));

        final modelRemovedUserForGroupWs mine = new modelRemovedUserForGroupWs();
        mine.setIdUser("u-b");
        mine.setGroupsRemoved(new HashMap<>(Map.of("g1", new modelExtraGroupUser())));
        wire(B).last().onUserRemoved(mine);
        assertFalse("left from another device of the account", temples.follows(B, "g1"));
        assertNull(temples.groupKey(B, "g1"));

        final modelDeletedWs deleted = new modelDeletedWs();
        deleted.setIdGroup("g2");
        wire(B).last().onGroupDeleted(deleted);
        assertFalse(temples.follows(B, "g2"));
        assertEquals(List.of("g3"), temples.groups(B).stream().map(modelGroup::getIdGroup).toList());
        assertTrue(events.contains("groupDeleted " + B + " g2"));
    }

    @Test
    public void onlyTheFollowedGroupsNotConnectedYetAreRegisteredAndOnlyWithTheKeys() {
        temples.sync("d-1");
        wire(B).last().onOpen();
        temples.connect(B, List.of(group("g1", "u-b", enumRefActionGroupSuivi.suivi)));
        assertEquals("no keys: nothing sent", List.of("connect u-b d-1 200-9"), wire(B).sent);

        wire(B).last().onPrivateKey(TempleFakes.keys());
        wire(B).last().onRegisteredGroups(registered(group("g1", "u-b", enumRefActionGroupSuivi.suivi)));
        temples.connect(B, List.of(group("g1", "u-b", enumRefActionGroupSuivi.suivi),
                group("g2", "u-b", enumRefActionGroupSuivi.suivi)));
        assertEquals(enumWs.registeredGroupsAndKeysWs + " kg", wire(B).sent.get(wire(B).sent.size() - 1));
        @SuppressWarnings("unchecked") final List<modelGroup> sent =
                (List<modelGroup>) wire(B).models.get(wire(B).models.size() - 1);
        assertEquals(List.of("g2"), sent.stream().map(modelGroup::getIdGroup).toList());
        assertEquals("nom g2", temples.groupName(B, "g2"));
        assertNull(temples.groupName(B, "g5"));
    }

    @Test
    public void anyEndIsTriedAgainAfterAMinuteAndForgetsTheKeysAndGroups() {
        openB();
        wire(B).last().onRegisteredGroups(registered(group("g1", "u-b", enumRefActionGroupSuivi.suivi)));
        wire(B).transportOpen = false;
        wire(B).last().onClose(1000, "bye");
        assertFalse(temples.isOpen(B));
        assertFalse(temples.follows(B, "g1"));
        assertTrue("a Shrine's stream opens again after a final end too", temples.live(B));
        clock.advance(Temples.RETRY_MS - 1);
        assertEquals(1, wire(B).connections.size());
        clock.advance(1);
        assertEquals(2, wire(B).connections.size());
        assertEquals("the stream only, the session there was open", 1, host.calls.stream()
                .filter(call -> call.startsWith("ensureOpen")).count());
    }

    @Test
    public void aStreamLostOnErrorIsTriedAgain() {
        openB();
        wire(B).transportOpen = false;
        wire(B).last().onError(new java.io.IOException("reset"));
        clock.advance(Temples.RETRY_MS);
        assertEquals(2, wire(B).connections.size());
    }

    @Test
    public void aRefusedVersionEndsTheShrineForGood() {
        openB();
        wire(B).last().onClose(obsolete.CLOSE_CODE, obsolete.REASON);
        assertFalse(temples.live(B));
        clock.advance(Temples.RETRY_MS * 3);
        assertEquals(1, wire(B).connections.size());
    }

    @Test
    public void anotherServerAtTheAddressEndsTheShrineForGood() {
        openB();
        otherServer.add(B);
        wire(B).transportOpen = false;
        wire(B).last().onError(new java.io.IOException("certificate"));
        assertFalse(temples.live(B));
        clock.advance(Temples.RETRY_MS * 2);
        assertEquals(1, wire(B).connections.size());
    }

    @Test
    public void aShrineUnderMaintenanceIsTriedAgainWhenItSaysWithinFiveAndSixtySeconds() {
        openB();
        wire(B).retryAfterMs = 0;
        wire(B).last().onClose(1013, maintenance.REASON);
        clock.advance(Temples.AWAY_MIN_MS);
        assertEquals(2, wire(B).connections.size());

        wire(B).last().onOpen();
        wire(B).last().onPrivateKey(TempleFakes.keys());
        wire(B).retryAfterMs = 600_000;
        wire(B).last().onClose(1013, maintenance.REASON);
        clock.advance(Temples.RETRY_MS - 1);
        assertEquals(2, wire(B).connections.size());
        clock.advance(1);
        assertEquals(3, wire(B).connections.size());
    }

    @Test
    public void aLostSessionLogsInAgainAfterAMinute() {
        openB();
        wire(B).last().onSessionLost();
        assertTrue(host.calls.contains("sessionLost " + B));
        assertFalse(temples.isOpen(B));
        clock.advance(Temples.RETRY_MS);
        assertEquals(2, host.calls.stream().filter(call -> call.equals("ensureOpen " + B)).count());
        assertEquals(2, wire(B).connections.size());
    }

    @Test
    public void aStoppedShrineIsNeverTriedAgain() {
        openB();
        temples.stop(B);
        assertFalse(temples.live(B));
        assertNull(temples.session(B));
        assertEquals(1, wire(B).closes);
        wire(B).last().onClose(1001, "going away");
        clock.advance(Temples.RETRY_MS * 3);
        assertEquals(1, wire(B).connections.size());

        temples.sync(null);
        assertTrue("wanted again by the next sync", temples.live(B));
        temples.stopAll();
        assertFalse(temples.live(B));
    }

    @Test
    public void aShrinesStreamNeverClosesOnItsOwnNorOnAFailedSend() {
        temples.sync("d-1");
        wire(B).last().onOpen();
        clock.advance(TempleSession.KEY_WAIT_MS * 2);
        assertEquals("no automatic closing", 0, wire(B).closes);

        wire(B).last().onPrivateKey(TempleFakes.keys());
        wire(B).last().onRegisteredGroups(registered(group("g1", "u-b", enumRefActionGroupSuivi.suivi)));
        wire(B).sendFails = true;
        final modelMessageGroup message = new modelMessageGroup();
        message.setIdGroup("g1");
        message.setKeyMessage("km");
        assertTrue(temples.session(B).message(message));
        assertEquals("a failed send does not close it", 0, wire(B).closes);
        assertFalse(journal.find(com.projectt48.T7.host.Journal.Level.WARN, "refusé : le flux est fermé").isEmpty());

        final modelMessageGroup elsewhere = new modelMessageGroup();
        elsewhere.setIdGroup("g5");
        elsewhere.setKeyMessage("km");
        assertFalse("a group not connected there", temples.session(B).message(elsewhere));
    }

    @Test
    public void theShrinesJournalNamesTheServer() {
        openB();
        final List<RecordingJournal.Line> lines =
                journal.find(com.projectt48.T7.host.Journal.Level.INFO, B + " : ouverture du flux");
        assertEquals(1, lines.size());
        assertEquals(Temples.TAG, lines.get(0).tag());
    }
}
