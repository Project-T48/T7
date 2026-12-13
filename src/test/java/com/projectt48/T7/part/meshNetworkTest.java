package com.projectt48.T7.part;

import com.projectt48.T6.enums.enumIdentityDocument;
import com.projectt48.T6.model.mesh.modelIdentityDevice;
import com.projectt48.T6.model.mesh.modelMeshCharter;
import com.projectt48.T6.model.mesh.modelMeshMessage;
import com.projectt48.T6.model.mesh.modelMeshReceipt;
import com.projectt48.T6.model.mesh.modelMeshSignal;
import com.projectt48.T7.interfaces.meshListener;
import com.projectt48.T7.interfaces.meshStore;
import com.projectt48.T7.interfaces.rtcEngine;
import com.projectt48.T7.records.iceServers;
import com.projectt48.T7.records.result;
import org.jspecify.annotations.Nullable;
import org.junit.Before;
import org.junit.Test;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Consumer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * The serverless groups end to end on the JVM: a fake HiF (certificates, receipts, the relay of the signals with the
 * checks HiF makes) and a fake WebRTC that joins two peers in memory. Everything runs on one queue, pumped by the test.
 */
public class meshNetworkTest {

    private final ArrayDeque<Runnable> queue = new ArrayDeque<>();
    private final long[] now = {1_800_000_000_000L};
    private fakeHif hif;
    private final Map<String, phone> phones = new HashMap<>();

    @Before
    public void setUp() {
        hif = new fakeHif();
    }

    private void pump() {
        for (int i = 0; i < 100_000 && !queue.isEmpty(); i++) queue.poll().run();
        assertTrue("the queue settles", queue.isEmpty());
    }

    private phone phone(String account) {
        final phone created = new phone(account);
        phones.put(account, created);
        created.network.start();
        created.online = true;
        created.network.online();
        pump();
        return created;
    }

    // ================================================================== the scenarios

    @Test
    public void aGroupIsCreatedJoinedAndTalksDirectlyBetweenPhones() {
        final phone bob = phone("bob");
        final phone ana = phone("ana");
        final modelMeshCharter created = bob.network.create(modelMeshCharter.CATCH_UP).value();
        assertNotNull(created);
        assertEquals(List.of("bob"), created.members());
        assertEquals(1, hif.creations);

        final modelMeshCharter invited = bob.network.invite(created.group(), "ana").value();
        assertNotNull(invited);
        assertEquals(2, invited.rev());
        pump();
        assertEquals(1, ana.invites.size());
        assertNotNull(ana.network.accept(created.group()).value());
        pump();

        assertEquals("bob heard the answer", List.of("ana:true"), bob.answers);
        assertTrue("linked", bob.linked.contains(created.group() + ":ana"));
        assertTrue("linked", ana.linked.contains(created.group() + ":bob"));
        assertEquals("one link only", 1, wire.links);
        assertTrue("relay only by default", wire.relayOnly);

        bob.network.send(created.group(), "salut");
        pump();
        assertEquals(List.of("bob:salut"), ana.texts);
        ana.network.send(created.group(), "bonjour");
        pump();
        assertEquals(List.of("ana:bonjour"), bob.texts);
        assertEquals("nothing went through HiF but the signals", 0, hif.messagesSeen);
    }

    @Test
    public void aRelayThisPhoneCannotReachRefusesTheCreationBeforeAnyPointAndTellsHiF() {
        final phone bob = phone("bob");
        wire.relayReached = false;
        assertEquals("relay", bob.network.create(modelMeshCharter.CATCH_UP).reason());
        assertEquals("HiF was never asked to create", 0, hif.creations);
        assertEquals(List.of("bob:false"), hif.relayReports);

        wire.relayReached = true;
        assertNotNull(bob.network.create(modelMeshCharter.CATCH_UP).value());
        assertEquals(List.of("bob:false", "bob:true"), hif.relayReports);
    }

    @Test
    public void credentialsFromBeforeARestartOfHifAreAskedAgainBeforeTheRelayIsJudged() {
        final phone bob = phone("bob");
        wire.relayReached = true;
        assertNotNull(bob.network.create(modelMeshCharter.CATCH_UP).value());
        assertTrue(bob.network.delete().successful());
        final int asked = hif.iceAsked;
        // HiF restarts: a new secret, the credentials bob keeps are refused by the relay
        hif.secret++;
        assertNotNull("asked again, the relay is reached", bob.network.create(modelMeshCharter.CATCH_UP).value());
        assertEquals(asked + 1, hif.iceAsked);
        assertEquals(List.of("bob:true", "bob:true"), hif.relayReports);
    }

    @Test
    public void aStreamOpenedAgainForgetsTheCredentialsOfTheRelay() {
        final phone bob = phone("bob");
        wire.relayReached = true;
        assertNotNull(bob.network.create(modelMeshCharter.CATCH_UP).value());
        final int asked = hif.iceAsked;
        bob.network.online();
        pump();
        assertTrue(bob.network.delete().successful());
        assertNotNull(bob.network.create(modelMeshCharter.CATCH_UP).value());
        assertEquals("asked again after the stream came back", asked + 1, hif.iceAsked);
    }

    @Test
    public void aRelayThisPhoneCannotReachRefusesToJoinAndTheInvitationStays() {
        final phone bob = phone("bob");
        final phone ana = phone("ana");
        wire.relayReached = true;
        final modelMeshCharter created = bob.network.create(modelMeshCharter.CATCH_UP).value();
        bob.network.invite(created.group(), "ana");
        pump();
        wire.relayReached = false;
        assertEquals("relay", ana.network.accept(created.group()).reason());
        pump();
        assertTrue("bob heard nothing", bob.answers.isEmpty());
        wire.relayReached = true;
        assertNotNull("the invitation stayed", ana.network.accept(created.group()).value());
    }

    @Test
    public void anEngineThatCannotTestLeavesTheRulesAsBefore() {
        final phone bob = phone("bob");
        assertNotNull(bob.network.create(modelMeshCharter.CATCH_UP).value());
        assertTrue("nothing reported", hif.relayReports.isEmpty());
    }

    @Test
    public void aMemberWhoArrivesLaterCatchesUpFromAnotherMember() {
        final phone bob = phone("bob");
        final phone ana = phone("ana");
        final phone cid = phone("cid");
        final String group = groupOf(bob, ana);
        bob.network.send(group, "un");
        ana.network.send(group, "deux");
        pump();

        // cid is invited while bob is away: it catches up from ana
        bob.network.invite(group, "cid");
        pump();
        bob.leaveStream();
        cid.network.accept(group);
        pump();
        assertEquals(Set.of("bob:un", "ana:deux"), new HashSet<>(cid.texts));
        assertEquals(2, cid.texts.size());
        assertTrue(cid.linked.contains(group + ":ana"));
        assertFalse(cid.linked.contains(group + ":bob"));
    }

    @Test
    public void inDirectHistoryNothingIsCaughtUp() {
        final phone bob = phone("bob");
        final phone ana = phone("ana");
        final phone cid = phone("cid");
        final String group = bob.network.create(modelMeshCharter.DIRECT).value().group();
        bob.network.invite(group, "ana");
        pump();
        ana.network.accept(group);
        pump();
        bob.network.send(group, "avant");
        pump();
        bob.network.invite(group, "cid");
        pump();
        cid.network.accept(group);
        pump();
        assertTrue(cid.linked.contains(group + ":bob"));
        assertEquals(List.of(), cid.texts);
        bob.network.send(group, "après");
        pump();
        assertEquals(List.of("bob:après"), cid.texts);
    }

    @Test
    public void theCreatorTakesAMemberOut() {
        final phone bob = phone("bob");
        final phone ana = phone("ana");
        final String group = groupOf(bob, ana);
        assertEquals(3, bob.network.remove(group, "ana").value().rev());
        pump();
        assertEquals(List.of(group + ":removed"), ana.gone);
        assertTrue(ana.network.groups().isEmpty());
        assertFalse(bob.linked.contains(group + ":ana"));
        assertTrue(ana.store.charters.isEmpty());
    }

    @Test
    public void oneGroupAtATimeDeletedBeforeAnotherIsCreated() {
        final phone bob = phone("bob");
        final phone ana = phone("ana");
        final String first = groupOf(bob, ana);
        assertEquals("one", bob.network.create(modelMeshCharter.CATCH_UP).reason());
        assertEquals(1, bob.network.groups().size());
        assertTrue(bob.network.delete().successful());
        pump();
        assertTrue(bob.network.groups().isEmpty());
        assertTrue(bob.store.charters.isEmpty());
        assertEquals(List.of(first + ":closed"), ana.gone);
        assertTrue(ana.network.groups().isEmpty());
        final String second = bob.network.create(modelMeshCharter.CATCH_UP).value().group();
        assertEquals(second, bob.network.groups().get(0).group());
    }

    @Test
    public void oneGroupPerAccountCreatedOrJoined() {
        final phone bob = phone("bob");
        final phone ana = phone("ana");
        final phone cid = phone("cid");
        final String first = groupOf(bob, ana);
        assertEquals("one", ana.network.create(modelMeshCharter.DIRECT).reason());
        final String second = cid.network.create(modelMeshCharter.DIRECT).value().group();
        cid.network.invite(second, "ana");
        pump();
        assertEquals("one", ana.network.accept(second).reason());
        assertEquals("the invitation waits", 1, ana.network.invitations().size());
        ana.network.leave(first);
        assertEquals(List.of(first + ":left"), ana.left);
        pump();
        assertTrue(ana.network.accept(second).successful());
    }

    @Test
    public void theLawLevelRuleIsChosenAtTheCreationAndKept() {
        final phone bob = phone("bob");
        final phone ana = phone("ana");
        final String group = bob.network.create(modelMeshCharter.CATCH_UP, true).value().group();
        assertTrue(bob.network.groups().get(0).level());
        bob.network.invite(group, "ana");
        pump();
        ana.network.accept(group);
        pump();
        assertEquals(2, bob.network.groups().get(0).rev());
        assertTrue(bob.network.groups().get(0).level());
        assertTrue(ana.network.groups().get(0).level());
    }

    @Test
    public void aMemberAwayLearnsTheDeletionFromHiF() {
        final phone bob = phone("bob");
        final phone ana = phone("ana");
        final String group = groupOf(bob, ana);
        ana.leaveStream();
        assertTrue(bob.network.leave(group).successful());
        // bug of 2026-12-06: the host learns that this device no longer holds the group
        assertEquals(List.of(group + ":deleted"), bob.left);
        assertTrue(bob.network.groups().isEmpty());
        pump();
        assertEquals(1, ana.network.groups().size());
        ana.comeBack();
        pump();
        assertEquals(List.of(group + ":deleted"), ana.gone);
        assertTrue(ana.store.charters.isEmpty());
    }

    @Test
    public void aGroupThisPhoneLostCanStillBeDeleted() {
        final phone bob = phone("bob");
        hif.serverFor("bob").create("another-phone");
        assertEquals("exists", bob.network.create(modelMeshCharter.DIRECT).reason());
        assertTrue(bob.network.delete().successful());
        assertTrue(bob.network.create(modelMeshCharter.DIRECT).successful());
        // nothing left at HiF: deleting again is not an error
        assertTrue(bob.network.delete().successful());
        assertTrue(bob.network.delete().successful());
    }

    @Test
    public void aCreationWhoseAnswerWasLostComesBackWithoutDeleting() {
        final phone bob = phone("bob");
        hif.answerLost = true;
        assertEquals("http-500", bob.network.create(modelMeshCharter.DIRECT).reason());
        assertTrue("HiF made it", hif.lastCreation.containsKey("bob"));
        // asked again: the same request, the same group, nothing deleted nor spent twice
        final result<modelMeshCharter> again = bob.network.create(modelMeshCharter.DIRECT);
        assertTrue(again.successful());
        assertEquals("g1", again.value().group());
        assertEquals(1, hif.creations);
        assertEquals(hif.requests.get(0), hif.requests.get(1));
        // the next creation, after a deletion, is another request
        assertTrue(bob.network.delete().successful());
        assertTrue(bob.network.create(modelMeshCharter.DIRECT).successful());
        assertNotEquals(hif.requests.get(1), hif.requests.get(2));
    }

    @Test
    public void aDeletionHiFCouldNotMakeKeepsTheGroup() {
        final phone bob = phone("bob");
        final String group = bob.network.create(modelMeshCharter.CATCH_UP).value().group();
        hif.deleteDown = true;
        assertEquals("network", bob.network.delete().reason());
        assertEquals(group, bob.network.groups().get(0).group());
        hif.deleteDown = false;
        assertTrue(bob.network.delete().successful());
        assertTrue(bob.network.groups().isEmpty());
    }

    @Test
    public void aMemberWhoLeavesIsTakenOutByTheCreator() {
        final phone bob = phone("bob");
        final phone ana = phone("ana");
        final phone cid = phone("cid");
        final String group = groupOf(bob, ana, cid);
        cid.network.leave(group);
        pump();
        assertEquals(List.of("bob", "ana"), bob.network.groups().get(0).members());
        assertEquals(List.of("bob", "ana"), ana.network.groups().get(0).members());
        assertTrue(cid.network.groups().isEmpty());
    }

    @Test
    public void aDeclinedInvitationTakesTheInviteeOut() {
        final phone bob = phone("bob");
        final phone ana = phone("ana");
        final String group = bob.network.create(modelMeshCharter.CATCH_UP).value().group();
        bob.network.invite(group, "ana");
        pump();
        ana.network.decline(group);
        pump();
        assertEquals(List.of("ana:false"), bob.answers);
        assertEquals(List.of("bob"), bob.network.groups().get(0).members());
    }

    /** Owner, 2026-12-08: « Qui peut m'inviter : personne » declines at once, nothing shown, the place freed. */
    @Test
    public void noOneMayInviteDeclinesAtOnceWithoutShowingIt() {
        final phone bob = phone("bob");
        final phone ana = phone("ana");
        ana.network.acceptInvitations(false);
        final String group = bob.network.create(modelMeshCharter.CATCH_UP).value().group();
        bob.network.invite(group, "ana");
        pump();
        assertTrue(ana.invites.isEmpty());
        assertTrue(ana.network.invitations().isEmpty());
        assertEquals(List.of("ana:false"), bob.answers);
        assertEquals(List.of("bob"), bob.network.groups().get(0).members());
        bob.network.check();
        pump();
        assertTrue("a knock does not show it either", ana.network.invitations().isEmpty());
    }

    @Test
    public void anInvitationWaitingBeforeNoOneMayInviteStaysToBeAnswered() {
        final phone bob = phone("bob");
        final phone ana = phone("ana");
        final String group = bob.network.create(modelMeshCharter.CATCH_UP).value().group();
        bob.network.invite(group, "ana");
        pump();
        ana.network.acceptInvitations(false);
        bob.network.check();
        pump();
        assertEquals(1, ana.network.invitations().size());
        assertTrue(ana.network.accept(group).successful());
    }

    @Test
    public void bothMembersKnockingAtOnceMakeOneLink() {
        final phone bob = phone("bob");
        final phone ana = phone("ana");
        final String group = groupOf(bob, ana);
        bob.leaveStream();
        ana.leaveStream();
        wire.closeAll();
        pump();
        bob.comeBack();
        ana.comeBack();
        pump();
        assertTrue(bob.linked.contains(group + ":ana"));
        assertTrue(ana.linked.contains(group + ":bob"));
        assertEquals("one open link", 1, wire.open());
    }

    @Test
    public void directOnlyWhenBothMembersAllowIt() {
        final phone bob = phone("bob");
        final phone ana = phone("ana");
        bob.network.allowDirect(true);
        // the relay in reserve (2026-12-08): without the box, bob would refuse ana's relay-only link
        bob.network.relayFallback(true);
        final String group = groupOf(bob, ana);
        assertTrue("ana did not allow it", wire.relayOnly);
        ana.network.allowDirect(true);
        wire.closeAll();
        pump();
        ana.leaveStream();
        ana.comeBack();
        pump();
        assertTrue(ana.linked.contains(group + ":bob"));
        assertFalse("both allowed it", wire.relayOnly);
    }

    /** Owner, 2026-12-08: the link follows what each phone asked; the relay only with the box ticked. */
    @Test
    public void thePathFollowsWhatBothPhonesAsked() {
        // my direct, my relay, its direct, its relay
        assertEquals(meshNetwork.PATH_RELAY, meshNetwork.path(false, true, false, true));
        assertEquals(meshNetwork.PATH_RELAY, meshNetwork.path(false, true, true, true));
        assertEquals(meshNetwork.PATH_BOTH, meshNetwork.path(true, true, true, true));
        assertEquals("one never takes the relay", meshNetwork.PATH_DIRECT, meshNetwork.path(true, false, true, true));
        assertEquals(meshNetwork.PATH_DIRECT, meshNetwork.path(true, false, true, false));
        assertNull("direct only against relay only", meshNetwork.path(true, false, false, true));
        assertNull(meshNetwork.path(false, true, true, false));
    }

    @Test
    public void aDirectOnlyLinkTakesNoRelayCandidate() {
        final String sdp = "v=0\r\na=candidate:1 1 udp 2122260223 10.0.0.2 5000 typ host\r\n"
                + "a=candidate:2 1 udp 8331263 1.2.3.4 3478 typ relay raddr 0.0.0.0 rport 0\r\n"
                + "a=candidate:3 1 udp 1686052607 5.6.7.8 6000 typ srflx raddr 10.0.0.2 rport 5000\r\n";
        final String kept = meshNetwork.withoutRelay(sdp);
        assertFalse(kept.contains("typ relay"));
        assertTrue(kept.contains("typ host") && kept.contains("typ srflx"));
        assertTrue(kept.startsWith("v=0\r\n") && kept.endsWith("\r\n"));
    }

    @Test
    public void directWithoutTheBoxGivesWebRtcNoRelay() {
        final phone bob = phone("bob");
        final phone ana = phone("ana");
        bob.network.allowDirect(true);
        ana.network.allowDirect(true);
        ana.network.relayFallback(true);
        final String group = groupOf(bob, ana);
        assertTrue(bob.linked.contains(group + ":ana"));
        assertFalse(wire.relayOnly);
        assertNull("bob never takes the relay: STUN only, and the fake HiF has none", wire.lastIce);
    }

    @Test
    public void theRouteOfAnOpenLinkIsTheEnginesAndNoneWithoutLink() {
        final phone bob = phone("bob");
        final phone ana = phone("ana");
        final String group = groupOf(bob, ana);
        assertEquals("the fake tells the relay", rtcEngine.ROUTE_RELAY, bob.network.route(group, "ana"));
        assertNull("nobody of that name", bob.network.route(group, "cid"));
        wire.closeAll();
        pump();
        assertNull("closed", bob.network.route(group, "ana"));
    }

    @Test
    public void directWithTheBoxOnBothSidesKeepsTheRelayInReserve() {
        final phone bob = phone("bob");
        final phone ana = phone("ana");
        bob.network.allowDirect(true);
        bob.network.relayFallback(true);
        ana.network.allowDirect(true);
        ana.network.relayFallback(true);
        final String group = groupOf(bob, ana);
        assertTrue(bob.linked.contains(group + ":ana"));
        assertFalse(wire.relayOnly);
        assertNotNull(wire.lastIce);
        assertTrue(wire.lastIce.urls().contains("turn:hif:3478"));
    }

    @Test
    public void directOnlyAgainstRelayOnlyMakesNoLinkAndSaysWhy() {
        final phone bob = phone("bob");
        final phone ana = phone("ana");
        bob.network.allowDirect(true);
        final String group = groupOf(bob, ana);
        assertFalse(bob.linked.contains(group + ":ana"));
        assertEquals("one open link", 0, wire.open());
        final List<String> said = new ArrayList<>(bob.problems);
        said.addAll(ana.problems);
        assertTrue(said.toString(), said.contains(group + ":ana:relay-only") || said.contains(group + ":bob:direct-only"));
    }

    @Test
    public void aDirectThatCannotBeMadeWithoutTheBoxSaysSo() {
        final phone bob = phone("bob");
        final phone ana = phone("ana");
        bob.network.allowDirect(true);
        ana.network.allowDirect(true);
        wire.failAll = true;
        final String group = groupOf(bob, ana);
        assertFalse(bob.linked.contains(group + ":ana"));
        final List<String> said = new ArrayList<>(bob.problems);
        said.addAll(ana.problems);
        assertTrue(said.toString(), said.contains(group + ":ana:direct") || said.contains(group + ":bob:direct"));
    }

    @Test
    public void withoutTheRelayAndWithoutDirectThereIsNoLink() {
        hif.relayOff = true;
        final phone bob = phone("bob");
        final phone ana = phone("ana");
        final String group = groupOf(bob, ana);
        assertFalse(bob.linked.contains(group + ":ana"));
        assertTrue(ana.problems.contains(group + ":bob:relay"));
    }

    @Test
    public void aMessageNotSignedByItsAuthorsDeviceIsDropped() {
        final phone bob = phone("bob");
        final phone ana = phone("ana");
        final String group = groupOf(bob, ana);
        // a message in ana's name, signed by another key with ana's certificate
        final meshDocument.key other = meshDocument.key.generate();
        final String forged = meshDocument.sign(enumIdentityDocument.meshMessage, other,
                new modelMeshMessage(group, "ana", 1, modelMeshMessage.TEXT, "faux", now[0])).compact();
        wire.inject("bob", "{\"t\":\"msg\",\"doc\":\"" + forged + "\",\"device\":\"" + ana.store.certificate + "\"}");
        pump();
        assertEquals(List.of(), bob.texts);
        // and one by a stranger to the group, signed properly, is dropped too
        final phone dan = phone("dan");
        dan.network.create(modelMeshCharter.DIRECT);
        final meshDocument.key danKey = meshDocument.key.of(dan.store.seed);
        final String stranger = meshDocument.sign(enumIdentityDocument.meshMessage, danKey,
                new modelMeshMessage(group, "dan", 1, modelMeshMessage.TEXT, "intrus", now[0])).compact();
        wire.inject("bob", "{\"t\":\"msg\",\"doc\":\"" + stranger + "\",\"device\":\"" + dan.store.certificate + "\"}");
        pump();
        assertEquals(List.of(), bob.texts);
    }

    @Test
    public void theAuthorChangesTheirTextWithASignedEditAndNobodyElseCan() {
        final phone bob = phone("bob");
        final phone ana = phone("ana");
        final String group = groupOf(bob, ana);
        final long seq = bob.network.send(group, "bonjour").value().seq();
        pump();
        ana.texts.clear();

        assertTrue(bob.network.edit(group, seq, "bonsoir").successful());
        assertFalse("ana cannot change bob's text", ana.network.edit(group, seq, "pirate").successful());
        assertFalse("too long", bob.network.edit(group, seq, "x".repeat(meshNetwork.MAX_TEXT + 1)).successful());
        assertFalse("no such text", bob.network.edit(group, seq + 40, "rien").successful());
        pump();
        assertEquals(List.of("bob:" + com.projectt48.T7.internal.vigil.VigilEdits.body(seq, "bonsoir")), ana.texts);

        // an edit that names a later number than its own is no edit: dropped
        final meshDocument.key bobKey = meshDocument.key.of(bob.store.seed);
        final String odd = meshDocument.sign(enumIdentityDocument.meshMessage, bobKey,
                new modelMeshMessage(group, "bob", 50, "edit",
                        com.projectt48.T7.internal.vigil.VigilEdits.body(51, "plus tard"), now[0])).compact();
        ana.texts.clear();
        wire.inject("ana", "{\"t\":\"msg\",\"doc\":\"" + odd + "\",\"device\":\"" + bob.store.certificate + "\"}");
        pump();
        assertEquals(List.of(), ana.texts);
    }

    @Test
    public void aPhotoGoesFromPhoneToPhoneInPiecesCheckedAgainstItsSignedDigest() {
        final phone bob = phone("bob");
        final phone ana = phone("ana");
        final String group = groupOf(bob, ana);
        final byte[] photo = new byte[com.projectt48.T7.internal.vigil.VigilMedia.PIECE * 3 + 77];
        new java.util.Random(7).nextBytes(photo);

        final modelMeshMessage sent = bob.network.sendMedia(group, "image", "image/jpeg", photo).value();
        pump();
        assertEquals(List.of("bob:" + sent.seq()), ana.mediaCame);
        assertTrue(java.util.Arrays.equals(photo, ana.store.media(group, "bob", sent.seq())));

        assertFalse("too big", bob.network.sendMedia(group, "image", "image/jpeg",
                new byte[com.projectt48.T7.internal.vigil.VigilMedia.MAX_BYTES + 1]).successful());
        assertFalse("a video is not carried", bob.network.sendMedia(group, "video", "video/mp4", photo).successful());
        assertFalse("a sound must say it is one", bob.network.sendMedia(group, "sound", "image/png", photo).successful());
    }

    @Test
    public void theAuthorFollowsTheSizeAndSwitchesOfItsHif() {
        final phone bob = phone("bob");
        final phone ana = phone("ana");
        final String group = groupOf(bob, ana);
        final byte[] big = new byte[com.projectt48.T7.internal.vigil.VigilMedia.MAX_BYTES * 2];
        assertFalse("512 KB by default", bob.network.sendMedia(group, "image", "image/jpeg", big).successful());

        // the instance chose 2 MB: bob sends 1 MB, and ana, who takes up to 4 MB from anyone, gets it
        hif.media = new meshNetwork.mediaRules(2048 * 1024, true, false);
        final modelMeshMessage sent = bob.network.sendMedia(group, "image", "image/jpeg", big).value();
        pump();
        assertTrue(java.util.Arrays.equals(big, ana.store.media(group, "bob", sent.seq())));
        assertEquals("sounds switched off on this HiF", "media-off",
                bob.network.sendMedia(group, "sound", "audio/mp4", new byte[10]).reason());
    }

    @Test
    public void piecesThatDoNotMatchTheSignedDigestAreNotKept() {
        final phone bob = phone("bob");
        final phone ana = phone("ana");
        final String group = groupOf(bob, ana);
        final byte[] photo = new byte[1000];
        final modelMeshMessage sent = bob.network.sendMedia(group, "image", "image/png", photo).value();
        // bob's device now holds other bytes than the ones signed: ana asks, checks and refuses them
        bob.store.media(group, "bob", sent.seq(), new byte[1000 - 1]);
        bob.store.media.put(group + "/bob/" + sent.seq(), "x".repeat(1000).getBytes());
        pump();
        assertEquals(List.of(), ana.mediaCame);
        assertNull(ana.store.media(group, "bob", sent.seq()));
    }

    @Test
    public void onlyTheCreatorNamesTheGroup() {
        final phone bob = phone("bob");
        final phone ana = phone("ana");
        final String group = groupOf(bob, ana);
        assertTrue(bob.network.rename(group, "Les amis").successful());
        assertFalse(ana.network.rename(group, "Moi").successful());
        pump();
        assertEquals(List.of("bob:name:Les amis"), ana.names);
    }

    @Test
    public void aCertificateCloseToItsEndIsRenewedAndTheCharterSignedAgain() {
        final phone bob = phone("bob");
        final phone ana = phone("ana");
        final String group = groupOf(bob, ana);
        final long rev = bob.network.groups().get(0).rev();
        now[0] += 28L * 24 * 3600 * 1000;
        bob.network.send(group, "encore là");
        pump();
        assertEquals(2, hif.certificates.get("bob").intValue());
        assertEquals(rev + 1, bob.network.groups().get(0).rev());
        assertEquals(rev + 1, ana.network.groups().get(0).rev());
        assertEquals(List.of("bob:encore là"), ana.texts);
    }

    @Test
    public void anInvitationFromSomeoneElseThanTheCreatorIsIgnored() {
        final phone bob = phone("bob");
        final phone ana = phone("ana");
        final String group = bob.network.create(modelMeshCharter.CATCH_UP).value().group();
        bob.network.invite(group, "ana");
        pump();
        final String charter = bob.store.charters.get(group);
        ana.invites.clear();
        // cid is not the creator: an invitation in its name (HiF would refuse it) is not shown
        ana.network.receive(new modelMeshSignal(charter, "cid", "ana", modelMeshSignal.INVITE, ""));
        pump();
        assertTrue(ana.invites.isEmpty());
    }

    @Test
    public void anInvitationLostByARestartComesBackWithAKnock() {
        final phone bob = phone("bob");
        final phone ana = phone("ana");
        final String group = bob.network.create(modelMeshCharter.CATCH_UP).value().group();
        bob.network.invite(group, "ana");
        pump();
        // ana's phone restarts before answering: the invitation was in memory only
        final phone again = new phone("ana");
        phones.put("ana", again);
        again.network.start();
        again.online = true;
        again.network.online();
        pump();
        assertTrue(again.invites.isEmpty());
        bob.leaveStream();
        bob.comeBack();
        pump();
        assertEquals(1, again.invites.size());
        // declined: the next knocks do not bring it back
        again.network.decline(group);
        bob.network.invite(group, "cid");
        pump();
        again.invites.clear();
        bob.leaveStream();
        bob.comeBack();
        pump();
        assertTrue(again.invites.isEmpty());
    }

    @Test
    public void aCreatorWhoLostTheRightLosesTheGroupOnEveryPhone() {
        final phone bob = phone("bob");
        final phone ana = phone("ana");
        final phone cid = phone("cid");
        final String group = groupOf(bob, ana, cid);
        ana.network.send(group, "avant");
        pump();
        hif.revoked.add("bob");
        // only ana checks: the others learn it from her, and each asks HiF before deleting
        ana.network.check();
        pump();
        for (phone each : List.of(bob, ana, cid)) {
            assertEquals(each.account, List.of(group + ":revoked"), each.gone);
            assertTrue(each.account, each.network.groups().isEmpty());
            assertTrue(each.account, each.store.charters.isEmpty());
            assertTrue(each.account, each.store.messages.isEmpty());
        }
    }

    @Test
    public void aRevokedNoticeHiFDoesNotConfirmDeletesNothing() {
        final phone bob = phone("bob");
        final phone ana = phone("ana");
        final String group = groupOf(bob, ana);
        wire.inject("bob", "{\"t\":\"revoked\"}");
        pump();
        assertTrue(bob.gone.isEmpty());
        assertEquals(1, bob.network.groups().size());
        assertTrue(bob.linked.contains(group + ":ana"));
    }

    @Test
    public void theCheckChangesNothingForAGroupThatStands() {
        final phone bob = phone("bob");
        final phone ana = phone("ana");
        final String group = groupOf(bob, ana);
        final int links = wire.links;
        bob.network.check();
        ana.network.check();
        pump();
        assertEquals(links, wire.links);
        assertTrue(bob.linked.contains(group + ":ana"));
        assertTrue(bob.gone.isEmpty() && ana.gone.isEmpty());
    }

    // ================================================================== invitations waiting (owner, 2026-12-07)

    @Test
    public void anInviteeIsPendingApartUntilItAcceptsThenEveryMemberSeesItIn() {
        final phone bob = phone("bob");
        final phone ana = phone("ana");
        final phone cid = phone("cid");
        final String group = groupOf(bob, ana);
        bob.network.invite(group, "cid");
        pump();
        assertEquals("cid waits apart", List.of("cid"), bob.network.pending(group));
        assertEquals(now[0], bob.network.pendingSince(group, "cid"));
        assertEquals("ana knows cid is not in", List.of("cid"), ana.network.pending(group));
        assertTrue(bob.network.joined(group, "ana"));
        assertNotNull(cid.network.accept(group).value());
        pump();
        assertEquals(List.of(), bob.network.pending(group));
        assertEquals(List.of(), ana.network.pending(group));
        assertTrue(ana.network.joined(group, "cid"));
        assertEquals(0, bob.network.pendingSince(group, "cid"));
        assertEquals("the join is no text", List.of(), ana.texts);
    }

    @Test
    public void theCreatorCancelsAnInvitationAndTheInviteeNoLongerSeesIt() {
        final phone bob = phone("bob");
        final phone ana = phone("ana");
        final String group = bob.network.create(modelMeshCharter.CATCH_UP).value().group();
        bob.network.invite(group, "ana");
        pump();
        assertEquals(1, ana.network.invitations().size());
        bob.network.remove(group, "ana");
        pump();
        assertTrue(ana.network.invitations().isEmpty());
        assertEquals(List.of(group + ":cancelled"), ana.gone);
        assertEquals(List.of("bob"), bob.network.groups().get(0).members());
        assertEquals("nothing left to join", "invitation", ana.network.acceptInstead(group).reason());
    }

    @Test
    public void anInvitationWithoutAnswerGoesAfterADayOnBothPhones() {
        final phone bob = phone("bob");
        final phone ana = phone("ana");
        final String group = bob.network.create(modelMeshCharter.CATCH_UP).value().group();
        bob.network.invite(group, "ana");
        pump();
        assertEquals(now[0] + meshNetwork.INVITATION_MS, ana.network.invitationExpiresAt(group));
        now[0] += meshNetwork.INVITATION_MS - 1;
        assertEquals(1, ana.network.invitations().size());
        bob.network.check();
        pump();
        assertEquals("not yet", List.of("ana"), bob.network.pending(group));
        now[0] += 1;
        assertTrue(ana.network.invitations().isEmpty());
        assertEquals(0, ana.network.invitationExpiresAt(group));
        bob.network.check();
        pump();
        assertEquals(List.of("bob"), bob.network.groups().get(0).members());
        assertEquals(List.of(), bob.network.pending(group));
    }

    @Test
    public void aMemberInvitedBeforeARestartIsNeverTakenOutByItself() {
        final phone bob = phone("bob");
        phone("ana");
        final String group = bob.network.create(modelMeshCharter.CATCH_UP).value().group();
        bob.network.invite(group, "ana");
        pump();
        final phone again = new phone("bob");
        again.store.copyFrom(bob.store);
        again.network.start();
        assertEquals(List.of("ana"), again.network.pending(group));
        assertEquals("its time is not known", 0, again.network.pendingSince(group, "ana"));
        now[0] += 2 * meshNetwork.INVITATION_MS;
        again.network.check();
        pump();
        assertEquals(List.of("bob", "ana"), again.network.groups().get(0).members());
    }

    @Test
    public void acceptingInsteadLeavesTheGroupHeldThenJoins() {
        final phone bob = phone("bob");
        final phone ana = phone("ana");
        final phone cid = phone("cid");
        final String first = groupOf(bob, ana);
        final String second = cid.network.create(modelMeshCharter.DIRECT).value().group();
        cid.network.invite(second, "ana");
        pump();
        assertNotNull(ana.network.acceptInstead(second).value());
        pump();
        assertEquals(List.of(first + ":left"), ana.left);
        assertEquals(second, ana.network.groups().get(0).group());
        assertEquals(List.of("bob"), bob.network.groups().get(0).members());
        // the creator of a group deletes it to join another
        cid.network.invite(second, "bob");
        pump();
        assertNotNull(bob.network.acceptInstead(second).value());
        pump();
        assertEquals(List.of(first + ":deleted"), bob.left);
        assertEquals(second, bob.network.groups().get(0).group());
    }

    @Test
    public void aMemberWhoLeftWhileTheCreatorWasAwayIsTakenOutAtTheNextKnock() {
        final phone bob = phone("bob");
        final phone ana = phone("ana");
        final String group = groupOf(bob, ana);
        // the creator is unreachable: no link, no stream
        bob.network.stop();
        bob.leaveStream();
        pump();
        ana.network.leave(group);
        pump();
        assertEquals("the departure was lost", List.of("bob", "ana"), bob.network.groups().get(0).members());
        // ana's phone restarted meanwhile: what it left is not in its memory any more
        final phone again = new phone("ana");
        phones.put("ana", again);
        again.store.copyFrom(ana.store);
        again.network.start();
        again.online = true;
        bob.comeBack();
        pump();
        assertEquals(List.of("bob"), bob.network.groups().get(0).members());
        assertTrue("no invitation shown again", again.network.invitations().isEmpty());
        assertTrue(again.invites.isEmpty());
    }

    @Test
    public void aKnockOfAnInvitationNotAnsweredStillShowsItAgain() {
        final phone bob = phone("bob");
        phone("ana");
        final String group = bob.network.create(modelMeshCharter.CATCH_UP).value().group();
        bob.network.invite(group, "ana");
        pump();
        final phone again = new phone("ana");
        phones.put("ana", again);
        again.network.start();
        again.online = true;
        bob.network.check();
        pump();
        assertEquals(1, again.network.invitations().size());
        assertEquals(List.of("bob", "ana"), bob.network.groups().get(0).members());
    }

    @Test
    public void aFormerMemberInvitedAgainWaitsUntilItAccepts() {
        final phone bob = phone("bob");
        final phone ana = phone("ana");
        final String group = groupOf(bob, ana);
        ana.network.send(group, "avant");
        pump();
        ana.network.leave(group);
        pump();
        assertEquals(List.of("bob"), bob.network.groups().get(0).members());
        bob.network.invite(group, "ana");
        pump();
        assertEquals("her old texts do not make her in", List.of("ana"), bob.network.pending(group));
        // the creator's check knocks at her as invited: the invitation comes back, she is not taken out
        bob.network.check();
        pump();
        assertEquals(List.of("bob", "ana"), bob.network.groups().get(0).members());
        assertNotNull(ana.network.accept(group).value());
        pump();
        assertEquals(List.of(), bob.network.pending(group));
    }

    // ================================================================== helpers

    /** A group of the first phone, with the others in it and linked. */
    private String groupOf(phone creator, phone... members) {
        final String group = creator.network.create(modelMeshCharter.CATCH_UP).value().group();
        for (phone member : members) {
            creator.network.invite(group, member.account);
            pump();
            member.network.accept(group);
            pump();
        }
        return group;
    }

    /** A phone: its network, its store, what its listener heard. */
    private final class phone implements meshListener {
        final String account;
        final memoryStore store = new memoryStore();
        final meshNetwork network;
        boolean online;
        final List<modelMeshCharter> invites = new ArrayList<>();
        final List<String> answers = new ArrayList<>();
        final List<String> texts = new ArrayList<>();
        final List<String> names = new ArrayList<>();
        final Set<String> linked = new HashSet<>();
        final List<String> gone = new ArrayList<>();
        final List<String> left = new ArrayList<>();
        final List<String> problems = new ArrayList<>();
        final List<String> mediaCame = new ArrayList<>();

        phone(String account) {
            this.account = account;
            this.network = new meshNetwork(account, account + "-phone", hif.serverFor(account), store, wire.forAccount(account), this,
                    queue::add, () -> now[0]);
        }

        void leaveStream() {
            online = false;
        }

        void comeBack() {
            online = true;
            network.online();
        }

        @Override
        public void onInvite(modelMeshCharter charter) {
            invites.add(charter);
        }

        @Override
        public void onAnswer(String group, String member, boolean accepted) {
            answers.add(member + ":" + accepted);
        }

        @Override
        public void onMedia(String group, String author, long seq) {
            mediaCame.add(author + ":" + seq);
        }

        @Override
        public void onMessage(modelMeshMessage message) {
            if (modelMeshMessage.NAME.equals(message.kind())) {
                names.add(message.author() + ":name:" + message.body());
            } else {
                texts.add(message.author() + ":" + message.body());
            }
        }

        @Override
        public void onLink(String group, String member, boolean open) {
            if (open) linked.add(group + ":" + member);
            else linked.remove(group + ":" + member);
        }

        @Override
        public void onGone(String group, String why) {
            gone.add(group + ":" + why);
        }

        @Override
        public void onLeft(String group, boolean deleted) {
            left.add(group + ":" + (deleted ? "deleted" : "left"));
        }

        @Override
        public void onProblem(String group, String member, String reason) {
            problems.add(group + ":" + member + ":" + reason);
        }
    }

    /** The fake HiF: what MeshService and MeshSignals do, in memory. */
    private final class fakeHif {
        final meshDocument.key key = meshDocument.key.generate();
        final Map<String, Long> lastCreation = new HashMap<>();
        final Map<String, Long> lastDeletion = new HashMap<>();
        boolean deleteDown;
        /** The next creation is made, but its answer is lost on the way (a 500 of a proxy). */
        boolean answerLost;
        final List<String> requests = new ArrayList<>();
        final Map<String, meshNetwork.created> made = new HashMap<>();
        final Map<String, String> madeBy = new HashMap<>();
        final Map<String, Integer> certificates = new HashMap<>();
        int creations;
        int messagesSeen;
        boolean relayOff;
        /** The secret of the relay: drawn again at each start of HiF, the credentials asked before are refused. */
        int secret;
        int iceAsked;
        /** What each phone told HiF about the relay test, « account:true|false ». */
        final List<String> relayReports = new ArrayList<>();
        final Set<String> revoked = new HashSet<>();
        /** What this HiF says of the media of the Vigils (section contents). */
        meshNetwork.mediaRules media = meshNetwork.mediaRules.DEFAULTS;

        meshNetwork.server serverFor(String account) {
            return new meshNetwork.server() {
                @Override
                public meshNetwork.mediaRules media() {
                    return media;
                }

                @Override
                public result<iceServers> ice() {
                    if (relayOff) return result.failure("off");
                    iceAsked++;
                    return result.success(new iceServers(List.of("turn:hif:3478"), "u" + secret, "p",
                            now[0] + 3_600_000));
                }

                @Override
                public result<String> certify(String nameT8, String publicKey) {
                    certificates.merge(account, 1, Integer::sum);
                    return result.success(meshDocument.sign(enumIdentityDocument.device, key,
                            new modelIdentityDevice(account, nameT8, publicKey, now[0],
                                    now[0] + 30L * 24 * 3600 * 1000)).compact());
                }

                @Override
                public result<meshNetwork.created> create(String request) {
                    requests.add(request);
                    if (lastCreation.getOrDefault(account, 0L) > lastDeletion.getOrDefault(account, 0L)) {
                        final meshNetwork.created last = made.get(account);
                        if (last != null && request.equals(madeBy.get(account))) return result.success(last);
                        return result.failure("exists");
                    }
                    creations++;
                    final String group = "g" + creations;
                    lastCreation.put(account, now[0]);
                    final String receipt = meshDocument.sign(enumIdentityDocument.meshReceipt, key,
                            new modelMeshReceipt(group, account, now[0])).compact();
                    now[0] += 1;
                    final meshNetwork.created created = new meshNetwork.created(group, receipt, 2.5, now[0] - 1);
                    made.put(account, created);
                    madeBy.put(account, request);
                    if (answerLost) {
                        answerLost = false;
                        return result.failure("http-500");
                    }
                    return result.success(created);
                }

                @Override
                public result<Long> delete() {
                    if (deleteDown) return result.failure("network");
                    final long created = lastCreation.getOrDefault(account, 0L);
                    if (created == 0 || lastDeletion.getOrDefault(account, 0L) >= created) {
                        return result.failure("none");
                    }
                    lastDeletion.put(account, now[0]);
                    return result.success(now[0]);
                }

                @Override
                public result<Map<String, String>> keys() {
                    return result.success(Map.of(key.kid(), key.publicKeyText()));
                }

                @Override
                public result<Boolean> relay(boolean reachable) {
                    relayReports.add(account + ":" + reachable);
                    return result.success(Boolean.FALSE);
                }

                @Override
                public boolean signal(modelMeshSignal signal) {
                    final phone sender = phones.get(account);
                    if (sender == null || !sender.online) return false;
                    fakeHif.this.relay(account, signal);
                    return true;
                }
            };
        }

        private void relay(String from, modelMeshSignal signal) {
            final String reason = check(signal.charter(), from, signal.to());
            final phone sender = phones.get(from);
            if (reason != null) {
                sender.network.receive(new modelMeshSignal(signal.charter(), signal.to(), from,
                        modelMeshSignal.REFUSED, signal.kind() + ":" + reason));
                return;
            }
            final phone addressee = phones.get(signal.to());
            if (addressee == null || !addressee.online) {
                sender.network.receive(new modelMeshSignal(signal.charter(), signal.to(), from,
                        modelMeshSignal.ABSENT, signal.kind()));
                return;
            }
            addressee.network.receive(new modelMeshSignal(signal.charter(), from, signal.to(), signal.kind(),
                    signal.body()));
        }

        /** What MeshService.check refuses, enough for these scenarios. */
        private @Nullable String check(String compact, String from, String to) {
            try {
                final modelMeshCharter charter = meshDocument.parse(compact).content(modelMeshCharter.class);
                final modelMeshReceipt receipt = meshDocument.parse(charter.receipt()).content(modelMeshReceipt.class);
                if (receipt.iat() != lastCreation.getOrDefault(charter.creator(), -1L)) return "stale";
                if (lastDeletion.getOrDefault(charter.creator(), 0L) >= receipt.iat()) return "deleted";
                if (revoked.contains(charter.creator())) return "revoked";
                if (!charter.members().contains(from) || !charter.members().contains(to) || from.equals(to)) {
                    return "member";
                }
                return null;
            } catch (meshDocument.refused unreadable) {
                return "charter";
            }
        }
    }

    // ================================================================== the fake WebRTC

    private final fakeWire wire = new fakeWire();

    /** Peers joined in memory: an offer names its peer, the answer joins the two. */
    private final class fakeWire implements rtcEngine {
        final Map<String, fakePeer> peers = new HashMap<>();
        int links;
        boolean relayOnly;
        /** The servers the last peer was made with. */
        @Nullable iceServers lastIce;
        /** The ICE checks of every link fail: the links close before opening. */
        boolean failAll;
        /** What the relay test answers; {@code null}: the engine cannot tell (the default of rtcEngine). */
        @Nullable Boolean relayReached;
        private int next;

        @Override
        public peer create(@Nullable iceServers ice, boolean relayOnly, events events) {
            throw new UnsupportedOperationException("forAccount");
        }

        /** The engine of one phone: its peers know whose they are. */
        rtcEngine forAccount(String account) {
            return new rtcEngine() {
                @Override
                public peer create(@Nullable iceServers ice, boolean relayOnly, events events) {
                    fakeWire.this.relayOnly = relayOnly;
                    fakeWire.this.lastIce = ice;
                    final fakePeer created = new fakePeer("p" + (++next), account, events);
                    peers.put(created.id, created);
                    return created;
                }

                @Override
                public void probe(iceServers ice, java.util.function.Consumer<@Nullable Boolean> reachable) {
                    // credentials from before a restart of HiF never reach its relay
                    reachable.accept(relayReached == null ? null
                            : relayReached && ice.username().equals("u" + hif.secret));
                }
            };
        }

        int open() {
            int count = 0;
            for (fakePeer peer : peers.values()) if (peer.open && peer.other != null) count++;
            return count / 2;
        }

        void closeAll() {
            for (fakePeer peer : new ArrayList<>(peers.values())) peer.close();
        }

        /** Sends a text to an account's open peers as if it came over the data channel. */
        void inject(String account, String text) {
            for (fakePeer peer : peers.values()) {
                if (peer.open && peer.account.equals(account)) queue.add(() -> peer.events.onText(text));
            }
        }

        final class fakePeer implements peer {
            final String id;
            final String account;
            final events events;
            @Nullable fakePeer other;
            boolean open;
            boolean closed;

            fakePeer(String id, String account, events events) {
                this.id = id;
                this.account = account;
                this.events = events;
            }

            @Override
            public void offer(Consumer<String> done, Consumer<String> failed) {
                done.accept("offer:" + id);
            }

            @Override
            public void answer(String offer, Consumer<String> done, Consumer<String> failed) {
                final fakePeer offerer = peers.get(offer.substring("offer:".length()));
                if (offerer == null || offerer.closed) {
                    failed.accept("gone");
                    return;
                }
                other = offerer;
                offerer.other = this;
                done.accept("answer:" + id);
            }

            @Override
            public void accept(String answer) {
                final fakePeer answerer = peers.get(answer.substring("answer:".length()));
                if (answerer == null || answerer != other || closed || answerer.closed) return;
                if (failAll) {
                    queue.add(events::onClosed);
                    queue.add(answerer.events::onClosed);
                    return;
                }
                links++;
                open = true;
                answerer.open = true;
                queue.add(events::onOpen);
                queue.add(answerer.events::onOpen);
            }

            @Override
            public String route() {
                return relayOnly ? rtcEngine.ROUTE_RELAY : rtcEngine.ROUTE_DIRECT;
            }

            @Override
            public boolean send(String text) {
                final fakePeer to = other;
                if (!open || to == null || to.closed) return false;
                queue.add(() -> to.events.onText(text));
                return true;
            }

            @Override
            public void close() {
                if (closed) return;
                closed = true;
                open = false;
                queue.add(events::onClosed);
                final fakePeer to = other;
                if (to != null && !to.closed) to.close();
            }
        }
    }

    /** The store of a phone, in memory. */
    private static final class memoryStore implements meshStore {
        byte @Nullable [] seed;
        @Nullable String certificate;
        Map<String, String> keys = new HashMap<>();
        final Map<String, String> charters = new HashMap<>();
        final Map<String, Map<String, TreeMap<Long, String[]>>> messages = new HashMap<>();
        final Map<String, byte[]> media = new HashMap<>();

        @Override
        public void media(String group, String author, long seq, byte[] bytes) {
            media.put(group + "/" + author + "/" + seq, bytes);
        }

        @Override
        public byte[] media(String group, String author, long seq) {
            return media.get(group + "/" + author + "/" + seq);
        }

        /** What a phone keeps across a restart: the same files. */
        void copyFrom(memoryStore other) {
            seed = other.seed;
            certificate = other.certificate;
            keys = new HashMap<>(other.keys);
            charters.putAll(other.charters);
            messages.putAll(other.messages);
        }

        @Override
        public byte @Nullable [] deviceSeed() {
            return seed;
        }

        @Override
        public void deviceSeed(byte[] seed) {
            this.seed = seed;
        }

        @Override
        public @Nullable String certificate() {
            return certificate;
        }

        @Override
        public void certificate(String certificate) {
            this.certificate = certificate;
        }

        @Override
        public Map<String, String> serverKeys() {
            return keys;
        }

        @Override
        public void serverKeys(Map<String, String> keys) {
            this.keys = new HashMap<>(keys);
        }

        @Override
        public List<String> charters() {
            return new ArrayList<>(charters.values());
        }

        @Override
        public void charter(String group, String charter) {
            charters.put(group, charter);
        }

        @Override
        public void forget(String group) {
            charters.remove(group);
            messages.remove(group);
        }

        @Override
        public boolean message(String group, String author, long seq, String message, String certificate) {
            final TreeMap<Long, String[]> byAuthor = messages.computeIfAbsent(group, g -> new HashMap<>())
                    .computeIfAbsent(author, a -> new TreeMap<>());
            if (byAuthor.containsKey(seq)) return false;
            byAuthor.put(seq, new String[]{message, certificate});
            return true;
        }

        @Override
        public List<String[]> messagesAfter(String group, String author, long seq) {
            final TreeMap<Long, String[]> byAuthor = messages.getOrDefault(group, Map.of()).get(author);
            return byAuthor == null ? List.of() : new ArrayList<>(byAuthor.tailMap(seq, false).values());
        }

        @Override
        public Map<String, Long> held(String group) {
            final Map<String, Long> held = new HashMap<>();
            for (Map.Entry<String, TreeMap<Long, String[]>> author : messages.getOrDefault(group, Map.of()).entrySet()) {
                long upTo = 0;
                while (author.getValue().containsKey(upTo + 1)) upTo++;
                held.put(author.getKey(), upTo);
            }
            return held;
        }
    }
}
