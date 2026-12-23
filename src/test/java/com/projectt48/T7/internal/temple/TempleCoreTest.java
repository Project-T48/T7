package com.projectt48.T7.internal.temple;

import com.projectt48.T6.enums.enumAlertType;
import com.projectt48.T6.enums.enumWs;
import com.projectt48.T6.model.modelAlert;
import com.projectt48.T6.model.modelGroup;
import com.projectt48.T6.model.modelMessageGroup;
import com.projectt48.T6.model.modelRegisteredGroupsWs;
import com.projectt48.T6.model.modelUserRegistered;
import com.projectt48.T6.model.modelUserUpdate;
import com.projectt48.T7.host.Journal;
import com.projectt48.T7.interfaces.streamListener;
import com.projectt48.T7.net.Reconnection;
import com.projectt48.T7.temple.TempleListener;
import com.projectt48.T7.temple.TempleSession;
import com.projectt48.T7.testkit.FakeClock;
import com.projectt48.T7.testkit.RecordingJournal;
import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * The life of the Sanctuary's stream, played with a fake stream, a fake host and a simulated clock: what T8's
 * {@code webSocketHiF} did before phase 3 of HiF T8-VERS-T7.md, and its defects D4, D7, D10.
 */
public class TempleCoreTest {

    private final TempleFakes.Wire wire = new TempleFakes.Wire();
    private final TempleFakes.Host host = new TempleFakes.Host();
    private final TempleFakes.Reconnect reconnect = new TempleFakes.Reconnect();
    private final FakeClock clock = new FakeClock(1_000);
    private final RecordingJournal journal = new RecordingJournal();
    private final List<String> heard = new ArrayList<>();
    private TempleCore session;

    private final TempleListener listener = new TempleListener() {
        @Override
        public void onResume(boolean resumed) {
            heard.add("resume " + resumed);
        }

        @Override
        public void onRegisteredGroups(modelRegisteredGroupsWs registered) {
            heard.add("registered");
        }

        @Override
        public void onAlert(modelAlert alert) {
            heard.add("alert");
            throw new IllegalStateException("screen gone");
        }
    };

    @Before
    public void build() {
        session = new TempleCore(wire, host, listener, Runnable::run, clock, journal, attempt -> {
            reconnect.attempt = attempt;
            return reconnect;
        });
    }

    /** Opens a stream and gives it its key. */
    private streamListener establish() {
        session.connect("u-1", "d-1");
        final streamListener stream = wire.last();
        wire.transportOpen = true;
        stream.onOpen();
        stream.onPrivateKey(TempleFakes.keys());
        return stream;
    }

    private long count(String sent) {
        return wire.sent.stream().filter(line -> line.equals(sent)).count();
    }

    private static modelGroup group(String id) {
        final modelGroup group = new modelGroup();
        group.setIdGroup(id);
        return group;
    }

    // ---- opening and the key ----

    @Test
    public void aStreamOpensThenItsKeyEstablishesIt() {
        session.connect("u-1", "d-1");
        assertEquals(List.of("connect u-1 d-1 200-9"), wire.sent);
        assertEquals(List.of("manualStart"), reconnect.calls);
        final streamListener stream = wire.last();
        stream.onOpen();
        assertTrue(session.isOpen());
        assertNull(host.keys);
        stream.onPrivateKey(TempleFakes.keys());
        assertNotNull(host.keys);
        assertEquals(List.of("opened", "keysArrived false", "established false"), host.calls);
        // the key lifted the automatic closing
        clock.advance(TempleSession.KEY_WAIT_MS * 2);
        assertFalse(host.calls.contains("closing"));
        assertEquals(0, host.threadDepth);
    }

    @Test
    public void anOpenStreamIsNotOpenedTwice() {
        establish();
        session.connect("u-1", "d-1");
        assertEquals(1, wire.connections.size());
    }

    @Test
    public void withoutItsKeyTheStreamClosesAfterThirtySecondsAsALossTriedAgain() {
        session.connect("u-1", "d-1");
        final streamListener stuck = wire.last();
        stuck.onOpen();
        clock.advance(TempleSession.KEY_WAIT_MS - 1);
        assertFalse(host.calls.contains("closing"));
        clock.advance(1);
        assertEquals(1, wire.closes);
        assertFalse(session.isOpen());
        assertEquals(1, journal.find(Journal.Level.WARN, "la clé de session n'est pas arrivée en 30 s").size());
        // bug of 2026-12-06: it was an end, which stopped the series of tries; it is a loss now
        assertTrue(reconnect.calls.contains("lost true"));
        assertTrue(session.isRetrying());
        assertTrue(host.calls.contains("ended failureExitWs"));
        assertFalse("the services stay for the next try", host.calls.contains("closing"));
        // the late close of the stuck stream does not end the series
        stuck.onClose(1000, "closed by T7");
        assertFalse(reconnect.calls.contains("stop"));
        assertTrue(session.isRetrying());
    }

    @Test
    public void aRenewedKeyAnnouncesNothingAgain() {
        final streamListener stream = establish();
        host.calls.clear();
        reconnect.calls.clear();
        stream.onPrivateKey(TempleFakes.keys());
        assertEquals(List.of("keysArrived true", "established false"), host.calls);
        assertFalse(reconnect.calls.contains("established"));
    }

    @Test
    public void afterALossTheBubbleAsksItsGroupsAgain() {
        final streamListener stream = establish();
        stream.onClose(1012, "restart");
        assertTrue(session.isRetrying());
        reconnect.recovery = new Reconnection.Recovery(true, true);
        host.calls.clear();
        reconnect.attempt.run();
        final streamListener again = wire.last();
        again.onOpen();
        again.onPrivateKey(TempleFakes.keys());
        assertTrue(host.calls.contains("established true"));
        assertFalse(session.isRetrying());
        assertEquals(1, journal.find(Journal.Level.INFO, "reconnexion réussie").size());
    }

    // ---- the sends ----

    @Test
    public void sendsWaitForTheKeyThenLeaveInOrder() {
        session.connect("u-1", "d-1");
        final streamListener stream = wire.last();
        stream.onOpen();
        final modelUserUpdate update = new modelUserUpdate();
        update.setKeyForUpdate("k");
        final modelUserRegistered registered = new modelUserRegistered();
        registered.setKeyUserRegistered("k");
        registered.setIdUserRegistered("someone-else");
        session.report("a report");
        session.updateUser(update);
        session.requestUsers(registered);
        assertEquals(1, wire.sent.size());

        stream.onPrivateKey(TempleFakes.keys());
        assertEquals(List.of("connect u-1 d-1 200-9", "notificationReportWs ks", "notificationUpdateUser null",
                "registeredUserWs null"), wire.sent);
        // HiF requires the requester to be the account of the session
        assertEquals("u-1", registered.getIdUserRegistered());
    }

    @Test
    public void atMostThirtyTwoSendsWait() {
        session.connect("u-1", "d-1");
        final streamListener stream = wire.last();
        stream.onOpen();
        for (int i = 0; i < 40; i++) session.report("report " + i);
        stream.onPrivateKey(TempleFakes.keys());
        assertEquals(TempleSession.PENDING_MAX, count("notificationReportWs ks"));
    }

    @Test
    public void theWaitingSendsGoWithTheStream() {
        session.connect("u-1", "d-1");
        final streamListener stream = wire.last();
        stream.onOpen();
        session.report("a report");
        stream.onClose(1012, "restart");
        reconnect.attempt.run();
        wire.last().onOpen();
        wire.last().onPrivateKey(TempleFakes.keys());
        assertEquals(0, count("notificationReportWs ks"));
    }

    @Test
    public void aRegistrationWithoutAnswerIsSentAgainOnceAndTheStreamStaysOpen() {
        establish();
        session.register(List.of(group("g-1")), "test");
        assertEquals(1, count("registeredGroupsAndKeysWs kg"));
        clock.advance(TempleSession.REGISTRATION_ANSWER_MS);
        assertEquals(2, count("registeredGroupsAndKeysWs kg"));
        clock.advance(TempleSession.REGISTRATION_ANSWER_MS);
        assertEquals(2, count("registeredGroupsAndKeysWs kg"));
        assertEquals(1, journal.find(Journal.Level.WARN, "inscription toujours sans réponse de HiF").size());
        // D10: a registration left without answer no longer closes a stream that works
        assertTrue(session.isOpen());
        assertFalse(host.calls.contains("closing"));
    }

    @Test
    public void anAnsweredRegistrationIsNotSentAgain() {
        final streamListener stream = establish();
        session.register(List.of(group("g-1")), "test");
        stream.onRegisteredGroups(new modelRegisteredGroupsWs());
        assertEquals(List.of("registered"), heard);
        clock.advance(TempleSession.REGISTRATION_ANSWER_MS * 2);
        assertEquals(1, count("registeredGroupsAndKeysWs kg"));
    }

    @Test
    public void aRegistrationWaitsForTheKeyAndAnEmptyOneIsNotSent() {
        session.connect("u-1", "d-1");
        final streamListener stream = wire.last();
        stream.onOpen();
        session.register(List.of(group("g-1")), "test");
        session.register(List.of(), "test");
        assertEquals(0, count("registeredGroupsAndKeysWs kg"));
        stream.onPrivateKey(TempleFakes.keys());
        assertEquals(1, count("registeredGroupsAndKeysWs kg"));
        assertEquals(1, journal.find(Journal.Level.WARN, "inscription vide non envoyée (test)").size());
    }

    @Test
    public void leavingGroupsNeedsAnOpenStream() {
        session.leaveGroups(List.of("g-1"));
        assertTrue(wire.sent.isEmpty());
        establish();
        session.leaveGroups(List.of("g-1"));
        assertEquals(1, count("notificationDisconnectToGroups kd"));
    }

    @Test
    public void aMessageLeavesOnlyFromAReadyGroup() {
        final modelMessageGroup message = new modelMessageGroup();
        message.setIdGroup("g-1");
        message.setKeyMessage("km");
        assertFalse(session.message(message));
        establish();
        assertFalse(session.message(message));
        host.readyGroups.add("g-1");
        assertTrue(session.message(message));
        assertEquals(1, count("notificationMessageWs null"));
    }

    @Test
    public void theWeakAlertsFollowTheChoice() {
        establish();
        session.subscribeAlerts(false, Set.of());
        int weak = 0;
        for (enumAlertType type : enumAlertType.values()) if (type.level() == enumAlertType.Level.weak) weak++;
        assertEquals(weak, wire.subscriptions.size());
        assertTrue(wire.subscriptions.stream().allMatch(line -> line.endsWith("=false")));
    }

    @Test
    public void aFailedSendClosesTheStreamOnceWithoutLooping() {
        // closing asks the bubble to leave its groups: that send fails too, and must not close again
        final streamListener stream = establish();
        host.onClosing = () -> session.leaveGroups(List.of("g-1"));
        wire.sendFails = true;
        session.announceGroup(group("g-1"));
        assertTrue(host.calls.contains("closing"));
        assertEquals(1, journal.find(Journal.Level.INFO, "fermeture du flux demandée par TempleSession.send").size());
        assertFalse(session.isOpen());
        assertNull(host.keys);
        assertNotNull(stream);
    }

    // ---- the ends of the stream ----

    @Test
    public void aRenewalReopensAtOnceSilentlyButOnlyOnceBeforeTheKey() {
        session.connect("u-1", "d-1");
        wire.last().onOpen();
        wire.last().onClose(1013, "sessionRenewed");
        // D7: opened again at once with the new token, nothing announced
        assertEquals(2, wire.connections.size());
        assertFalse(host.calls.stream().anyMatch(call -> call.startsWith("ended")));
        assertFalse(session.isOpen());
        // a second renewal before the key goes the ordinary way: it cannot loop
        wire.last().onClose(1013, "sessionRenewed");
        assertEquals(2, wire.connections.size());
        assertTrue(reconnect.calls.contains("lost true"));
        assertTrue(host.calls.contains("ended normalExitWs"));
    }

    @Test
    public void onceEstablishedARenewalMayReopenAgain() {
        establish();
        wire.last().onClose(1013, "sessionRenewed");
        wire.last().onOpen();
        wire.last().onPrivateKey(TempleFakes.keys());
        wire.last().onClose(1013, "sessionRenewed");
        assertEquals(3, wire.connections.size());
    }

    @Test
    public void theLateCloseOfAReplacedStreamUndoesNothing() {
        session.connect("u-1", "d-1");
        final streamListener old = wire.last();
        old.onOpen();
        old.onClose(1013, "sessionRenewed");
        final streamListener current = wire.last();
        current.onOpen();
        old.onClose(1000, "gone");
        old.onPrivateKey(TempleFakes.keys());
        assertTrue(session.isOpen());
        assertNull(host.keys);
        assertFalse(host.calls.stream().anyMatch(call -> call.startsWith("ended")));
        assertEquals(1, journal.find(Journal.Level.INFO, "(flux remplacé)").size());
    }

    @Test
    public void aFullTempleIsSaidOnceAndTriedAgain() {
        establish();
        wire.last().onClose(1013, "server_full");
        assertTrue(host.calls.containsAll(List.of("capacity server_full", "ended normalExitWs")));
        assertTrue(reconnect.calls.contains("refusedForNow true"));
        // bug of 2026-12-06: the screens see a retry, and the services stay for it
        assertTrue(session.isRetrying());
        assertFalse(host.calls.contains("closing"));
        host.calls.clear();
        reconnect.attempt.run();
        wire.last().onClose(1013, "server_full");
        assertEquals(List.of("capacity server_full"), host.calls);
    }

    @Test
    public void aRefusedVersionIsFinal() {
        establish();
        wire.last().onClose(4426, "obsolete");
        assertTrue(reconnect.calls.contains("stop"));
        assertTrue(host.calls.containsAll(List.of("ended normalExitWs", "closing", "closed", "obsolete")));
        assertFalse(session.isRetrying());
    }

    @Test
    public void anExcludedAccountIsSentToTheLoginAndNothingIsTriedAgain() {
        establish();
        wire.last().onClose(4403, "excluded:9000");
        assertTrue(reconnect.calls.contains("stop"));
        assertTrue(host.calls.toString(), host.calls.containsAll(List.of("ended normalExitWs", "closing", "closed", "sessionLost")));
        assertFalse(session.isRetrying());
    }

    @Test
    public void maintenanceWaitsAsLongAsTheTempleSaid() {
        establish();
        wire.retryAfterMs = 45_000;
        wire.last().onClose(1013, "maintenance");
        assertTrue(reconnect.calls.contains("serverAway 45000"));
        assertTrue(host.calls.contains("ended normalExitWs"));
        // bug of 2026-12-06: the screens closed the stream for good when they saw no retry, and each try had to start
        // the services again from the background
        assertTrue(session.isRetrying());
        assertFalse(host.calls.contains("closing"));
    }

    @Test
    public void theKeyLockIsToldOnceUntilTheKeysComeBack() {
        establish();
        wire.last().onClose(1013, "keys");
        assertTrue(session.keysRefused());
        assertTrue(host.calls.contains("keysRefused true"));
        assertTrue(host.calls.contains("ended failureExitWs"));
        assertEquals(1, journal.find(Journal.Level.WARN, "clés du compte indisponibles (1013 keys)").size());
        assertEquals("T8Login", journal.find(Journal.Level.WARN, "1013 keys").get(0).tag());

        reconnect.attempt.run();
        wire.last().onClose(1013, "keys");
        assertTrue(host.calls.contains("keysRefused false"));

        reconnect.attempt.run();
        wire.last().onOpen();
        wire.last().onPrivateKey(TempleFakes.keys());
        assertFalse(session.keysRefused());
        assertEquals(1, journal.find(Journal.Level.INFO, "clés du compte de nouveau disponibles").size());
        host.calls.clear();
        wire.last().onClose(1013, "keys");
        assertTrue(host.calls.contains("keysRefused true"));
    }

    @Test
    public void aTransientCloseIsALossAnnouncedOnce() {
        establish();
        wire.last().onClose(1012, "restart");
        assertTrue(reconnect.calls.contains("lost true"));
        assertTrue(session.isRetrying());
        assertEquals(1, host.calls.stream().filter(call -> call.equals("ended normalExitWs")).count());
        // bug of 2026-12-06: a loss tried again keeps the services, the try reopens the stream in them
        assertFalse(host.calls.contains("closing"));
        assertEquals(1, journal.find(Journal.Level.INFO, "perte réessayée : les services restent en place").size());
        reconnect.attempt.run();
        wire.last().onClose(1012, "restart");
        assertEquals(1, host.calls.stream().filter(call -> call.equals("ended normalExitWs")).count());
        assertFalse(journal.find(Journal.Level.INFO, "perte : T7 réessaie").isEmpty());
    }

    @Test
    public void aTransientCloseNobodyRetriesStillClosesTheServices() {
        establish();
        reconnect.wanted = false;
        wire.last().onClose(1012, "restart");
        assertFalse(session.isRetrying());
        assertTrue(host.calls.containsAll(List.of("ended normalExitWs", "closing", "closed")));
        assertEquals(1, journal.find(Journal.Level.INFO, "perte définitive").size());
    }

    @Test
    public void aFinalCloseEndsWithoutReconnection() {
        establish();
        wire.last().onClose(1000, "logout");
        assertTrue(reconnect.calls.contains("stop"));
        assertTrue(host.calls.containsAll(List.of("ended normalExitWs", "closing", "closed")));
        assertNull(host.keys);
        assertFalse(session.isRetrying());
        // D4: every end of stream is journaled with HiF's code and reason
        assertEquals(1, journal.find(Journal.Level.INFO, "fin du flux : code 1000 « logout »").size());
    }

    @Test
    public void anUnreadableMessageKeepsALiveStream() {
        establish();
        wire.last().onError(new IllegalStateException("bad payload"));
        assertTrue(session.isOpen());
        assertFalse(reconnect.calls.stream().anyMatch(call -> call.startsWith("lost")));
        wire.transportOpen = false;
        wire.last().onError(new IllegalStateException("reset"));
        assertTrue(reconnect.calls.contains("lost true"));
        assertTrue(host.calls.contains("ended failureExitWs"));
        // a loss on error does not stop the services
        assertFalse(host.calls.contains("closing"));
    }

    @Test
    public void aLostSessionAsksToLogInAgain() {
        establish();
        wire.last().onSessionLost();
        assertTrue(reconnect.calls.contains("stop"));
        assertTrue(host.calls.containsAll(List.of("ended failureExitWs", "sessionLost")));
        assertFalse(session.isOpen());
    }

    @Test
    public void stopEndsForGoodAndALateCloseSaysNothing() {
        final streamListener stream = establish();
        session.stop();
        assertTrue(reconnect.calls.contains("stop"));
        assertTrue(host.calls.containsAll(List.of("closing", "closed")));
        assertEquals(1, wire.closes);
        stream.onClose(1000, "closed");
        assertFalse(host.calls.stream().anyMatch(call -> call.startsWith("ended")));
    }

    @Test
    public void restartClosesAndLetsTheReconnectionOpenAgain() {
        establish();
        session.report("a report");
        session.restart();
        assertFalse(session.isOpen());
        assertEquals(1, wire.closes);
        assertTrue(reconnect.calls.contains("restart true"));
    }

    // ---- the reconnection ----

    @Test
    public void anAttemptOnAnOpenStreamDoesNothing() {
        establish();
        reconnect.attempt.run();
        assertEquals(1, wire.connections.size());
    }

    @Test
    public void anAttemptWithoutAccountStopsTheReconnection() {
        host.account = null;
        reconnect.attempt.run();
        assertTrue(reconnect.calls.contains("stop"));
        assertTrue(wire.connections.isEmpty());
    }

    @Test
    public void anAttemptReopensWhenTheServiceListensAndStartsItOtherwise() {
        reconnect.attempt.run();
        assertEquals(1, wire.connections.size());

        host.serviceListening = false;
        reconnect.calls.clear();
        reconnect.attempt.run();
        assertTrue(host.calls.contains("startService"));
        // the service then connects: an automatic start keeps the count of attempts
        session.connect("u-1", "d-1");
        assertFalse(reconnect.calls.contains("manualStart"));
        session.connect("u-1", "d-1");
        assertTrue(reconnect.calls.contains("manualStart"));
    }

    @Test
    public void aRefusedServiceLeavesItToTheSlowTriesAndTheNetwork() {
        host.serviceListening = false;
        host.refuseService = true;
        reconnect.attempt.run();
        assertTrue(reconnect.calls.contains("giveUp"));
        assertEquals(1, journal.find(Journal.Level.WARN, "relance du service du flux refusée").size());
        // the refused start does not count as automatic
        session.connect("u-1", "d-1");
        assertTrue(reconnect.calls.contains("manualStart"));
    }

    // ---- the guard of the callbacks ----

    @Test
    public void aListenerThatThrowsDoesNotKillTheStream() {
        final streamListener stream = establish();
        stream.onAlert(new modelAlert(enumAlertType.circleChange, "a-1", 1L, "u-1", "{}"));
        assertEquals(List.of("alert"), heard);
        assertEquals(1, journal.find(Journal.Level.ERROR, "onAlert : java.lang.IllegalStateException").size());
        assertEquals(0, host.threadDepth);
    }

    @Test
    public void theResumeIsJournaledAndPassedOn() {
        final streamListener stream = establish();
        stream.onResume(false);
        assertEquals(List.of("resume false"), heard);
        assertEquals(1, journal.find(Journal.Level.INFO, "flux neuf : tout est relu").size());
    }

    @Test
    public void theCloseCodesThatSayComeBackLater() {
        assertTrue(TempleCore.isTransient(1001));
        assertTrue(TempleCore.isTransient(1011));
        assertTrue(TempleCore.isTransient(1012));
        assertTrue(TempleCore.isTransient(1013));
        assertFalse(TempleCore.isTransient(1000));
        assertFalse(TempleCore.isTransient(1008));
        assertEquals(enumWs.normalExitWs, enumWs.valueOf("normalExitWs"));
    }
}
