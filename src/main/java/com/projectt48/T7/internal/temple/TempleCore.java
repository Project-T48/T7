package com.projectt48.T7.internal.temple;

import com.projectt48.T7.internal.net.ExclusionWatch;
import com.projectt48.T6.enums.enumAlertType;
import com.projectt48.T6.enums.enumWs;
import com.projectt48.T6.model.modelAlert;
import com.projectt48.T6.model.modelDeletedWs;
import com.projectt48.T6.model.modelGroup;
import com.projectt48.T6.model.modelInfoWs;
import com.projectt48.T6.model.modelKeyPrivateUser;
import com.projectt48.T6.model.modelMessageGroup;
import com.projectt48.T6.model.modelMessageWs;
import com.projectt48.T6.model.modelRegisteredGroupsWs;
import com.projectt48.T6.model.modelRemovedUserForGroupWs;
import com.projectt48.T6.model.modelReportedWsResponse;
import com.projectt48.T6.model.modelRequestGroupUserWs;
import com.projectt48.T6.model.modelUserRegistered;
import com.projectt48.T6.model.modelUserUpdate;
import com.projectt48.T6.model.modelUserWs;
import com.projectt48.T7.api.capacity;
import com.projectt48.T7.api.clientT7;
import com.projectt48.T7.api.maintenance;
import com.projectt48.T7.api.obsolete;
import com.projectt48.T7.herald.HeraldCatalogue;
import com.projectt48.T7.host.Clock;
import com.projectt48.T7.host.Journal;
import com.projectt48.T7.interfaces.streamListener;
import com.projectt48.T7.internal.host.Journals;
import com.projectt48.T7.net.Reconnection;
import com.projectt48.T7.temple.TempleListener;
import com.projectt48.T7.temple.TempleSession;
import com.projectt48.T7.temple.Temples;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * The {@link TempleSession}: T8's {@code webSocketHiF} before phase 3 of HiF T8-VERS-T7.md, without what touches
 * Android (services, screens, notifications), which goes through the {@link Host}.
 */
public final class TempleCore implements TempleSession {

    private final TempleWire wire;
    private final Host host;
    private final TempleListener listener;
    private final Executor writer;
    private final Clock clock;
    private final Journal journal;
    private final Reconnection reconnector;

    /**
     * The Shrine this session serves (its address), {@code null} for the Sanctuary (HiF T8-VERS-T7.md, phase 4). A
     * Shrine's stream keeps what T8's {@code InstanceStreams} did: no automatic closing, a failed send does not close
     * it, and every end that is not final by rule (refused version, another server at the address) is tried again.
     */
    private final @Nullable String shrine;
    private final String tag;
    private final String prefix;

    private final RegistrationWatch registrations = new RegistrationWatch();
    private final RenewedReopen renewedReopen = new RenewedReopen();
    private final KeyLock keyLock;

    /**
     * Reentrance guard of {@link #disconnect}: closing the stream asks the groups to leave, which goes through a send,
     * whose failure closed the stream in turn.
     */
    private final AtomicBoolean disconnecting = new AtomicBoolean(false);

    private final ConcurrentLinkedQueue<Runnable> pendingSends = new ConcurrentLinkedQueue<>();

    /** One timer for the automatic closing, replaced under this lock. */
    private final Object autoClosingLock = new Object();
    private Clock.@Nullable Scheduled autoClosing;

    /**
     * True from a loss that T7 retries until the stream is established again or closed on purpose (defect D7 of the
     * tests of 2026-11-25): the state button no longer takes the announcement of such a loss for an end.
     */
    private volatile boolean lossRetried = false;

    /**
     * Set just before the service starts for an automatic attempt: the {@link #connect} that follows does not start the
     * count of attempts again, as a start by the user does.
     */
    private volatile boolean automaticStart = false;

    /**
     * The listener of the current stream. T7 tells a listener of a close even when a newer stream replaced it; without
     * this mark, the late close of the old stream undid the new one.
     */
    private volatile @Nullable Connection active;

    public TempleCore(Supplier<clientT7> client, Host host, TempleListener listener, Executor writer, Clock clock,
                      Journal journal, Reconnection.NetworkWatch watch) {
        this(new ClientWire(client), host, listener, writer, clock, journal,
                attempt -> Reconnection.of(attempt, watch));
    }

    TempleCore(TempleWire wire, Host host, TempleListener listener, Executor writer, Clock clock, Journal journal,
               Function<Runnable, Reconnection> reconnection) {
        this(wire, host, listener, writer, clock, journal, reconnection, null);
    }

    /** @param shrine the address of the Shrine served, {@code null} for the Sanctuary */
    TempleCore(TempleWire wire, Host host, TempleListener listener, Executor writer, Clock clock, Journal journal,
               Function<Runnable, Reconnection> reconnection, @Nullable String shrine) {
        this.shrine = shrine;
        this.tag = shrine == null ? TAG : Temples.TAG;
        this.prefix = shrine == null ? "" : shrine + " : ";
        this.wire = wire;
        this.host = host;
        this.listener = listener;
        this.writer = writer;
        this.clock = clock;
        this.journal = journal;
        this.keyLock = new KeyLock(journal);
        this.reconnector = reconnection.apply(this::reconnectAttempt);
    }

    // =====================================================================
    // The life of the stream
    // =====================================================================

    @Override
    public boolean isOpen() {
        return host.streamOpen();
    }

    @Override
    public boolean isRetrying() {
        return lossRetried && !isOpen();
    }

    @Override
    public boolean keysRefused() {
        return keyLock.isRefused();
    }

    @Override
    public void connect(String idUser, String idMachine) {
        // a start by the user starts from zero; an automatic attempt keeps its count
        final boolean automatic = automaticStart;
        automaticStart = false;
        if (isOpen()) return;

        if (!automatic) {
            reconnector.manualStart();
            renewedReopen.reset();
        }
        openStream(idUser, idMachine);
    }

    private void openStream(String idUser, String idMachine) {
        // a Shrine's stream never closed on its own: HiF's beat and the light ping keep it (decision N1)
        if (shrine == null) scheduleAutoClosing();
        final String version = host.version();
        final Connection current = new Connection();
        active = current;
        // on the writer, like the close: a close asked just before cannot undo the opening that follows it
        writer.execute(() -> {
            try {
                wire.connect(idUser, idMachine, version, current);
            } catch (Exception e) {
                warn("ouverture du flux : " + e);
            }
        });
    }

    @Override
    public void stop() {
        lossRetried = false;
        reconnector.stop();
        automaticStart = false;
        // the close on purpose does not come back as a loss: its late onClose plays no failure sound and announces
        // nothing to the screens of a session the user just left
        active = null;
        disconnect("TempleSession.stop");
    }

    @Override
    public void restart() {
        // the late close of the old stream must undo nothing any more
        active = null;
        pendingSends.clear();
        host.streamOpen(false);
        closeOnWriter();
        reconnector.restart(host.bubbleListening());
    }

    /** An attempt of the reconnection, called by its timer (T7's {@link Reconnection}). */
    private void reconnectAttempt() {
        if (isOpen()) {
            info("reconnexion : tentative " + attemptText() + " inutile, le flux est ouvert");
            return;
        }
        final @Nullable String idUser = host.account();
        final @Nullable String idMachine = host.device();
        if (idUser == null || idUser.isEmpty() || idMachine == null || idMachine.isEmpty()) {
            // no account any more: the session was left meanwhile
            info("reconnexion arrêtée : plus de compte sur l'appareil");
            lossRetried = false;
            reconnector.stop();
            return;
        }
        if (host.serviceListening()) {
            // the service of the stream is still there: opening again is enough
            info("reconnexion : tentative " + attemptText() + ", le flux se rouvre");
            openStream(idUser, idMachine);
            return;
        }
        info("reconnexion : tentative " + attemptText() + ", le service du flux redémarre");
        // otherwise the service opens again, like the « relancer » button of the screen
        automaticStart = true;
        try {
            host.startService();
        } catch (RuntimeException e) {
            automaticStart = false;
            warn("relance du service du flux refusée : " + e + " ; T7 réessaie dans "
                    + com.projectt48.T7.internal.net.reconnection.slowRetryMs() / 1000 + " s, ou au retour du réseau");
            // the application may not start this service from the background: one try a minute (the application may
            // be in front by then) and a return of the network try again (bug of 2026-12-06)
            reconnector.giveUp();
        }
    }

    @Override
    public void disconnect(String from) {
        if (!disconnecting.compareAndSet(false, true)) return;
        // defect D4 (2026-11-23): which path ends the stream must be readable in Logcat
        info("fermeture du flux demandée par " + from);
        try {
            pendingSends.clear();
            host.closing();
            // on the writer: the request to leave the groups goes before the close
            closeOnWriter();
            host.streamOpen(false);
            host.keys(null);
            host.closed();
            removeAutoClosing();
        } finally {
            disconnecting.set(false);
        }
    }

    private void closeOnWriter() {
        writer.execute(() -> {
            try {
                wire.close();
            } catch (Exception e) {
                warn("fermeture du flux : " + e);
            }
        });
    }

    /**
     * Closes the stream when the server sent nothing within {@link #KEY_WAIT_MS}. The first message awaited is the
     * session key: without it no send is allowed, a stream that does not receive it is of no use.
     */
    private void scheduleAutoClosing() {
        synchronized (autoClosingLock) {
            if (autoClosing != null) autoClosing.cancel();
            autoClosing = clock.schedule(() -> {
                // defect D10 (tests of 2026-11-24): the log only named the timer's executor
                warn("fermeture automatique : la clé de session n'est pas arrivée en 30 s");
                keyNeverCame();
            }, KEY_WAIT_MS);
        }
    }

    /**
     * The session key did not come in time: the stream HiF accepted is of no use, and it is closed as a loss. It was
     * closed as an end (bug of 2026-12-06): a try against a HiF still starting, or too slow to answer, stopped the whole
     * series, and nothing took the stream back but the button. While the stream is wanted, T7 tries again.
     */
    private void keyNeverCame() {
        if (active == null) return;
        // the late close of this stream must not end the series
        active = null;
        closeOnWriter();
        streamLost(enumWs.failureExitWs, false);
    }

    private void removeAutoClosing() {
        synchronized (autoClosingLock) {
            if (autoClosing != null) {
                autoClosing.cancel();
                autoClosing = null;
            }
        }
    }

    // =====================================================================
    // The sends
    // =====================================================================

    @Override
    public void register(@Nullable List<modelGroup> groups, String from) {
        register(groups == null ? null : new ArrayList<>(groups), false, from);
    }

    /**
     * Sends a registration of groups and watches for HiF's answer (defect D10 of the tests of 2026-11-24): it no longer
     * arms the auto-closing, which closed a working stream 30 s after a registration HiF did not answer. Without answer
     * the registration is sent again once, then only journaled.
     */
    private void register(@Nullable ArrayList<modelGroup> groups, boolean retry, String from) {
        final @Nullable String key = actionKey(modelKeyPrivateUser::getKeyGroup);
        if (!isOpen() || key == null) {
            waitForKey(() -> register(groups, retry, from));
            return;
        }
        final int count = groups == null ? 0 : groups.size();
        if (count == 0) {
            // HiF answers nothing to an empty list: the wait for its answer would never end
            warn("inscription vide non envoyée (" + from + ")");
            return;
        }
        info((retry ? "inscription renvoyée : " : "inscription : ") + count + " groupe(s), demandée par " + from);
        final long number = registrations.sent();
        final @Nullable Connection stream = active;
        send(enumWs.registeredGroupsAndKeysWs, groups, key);
        clock.schedule(() -> {
            // answered, or the stream changed meanwhile (the new one registers its groups itself)
            if (!registrations.unanswered(number) || active != stream || !isOpen()) return;
            if (retry) {
                warn("inscription toujours sans réponse de HiF : le flux reste ouvert (" + from + ")");
                return;
            }
            warn("inscription sans réponse de HiF depuis " + REGISTRATION_ANSWER_MS / 1000
                    + " s : renvoyée une fois (" + from + ")");
            register(groups, true, from);
        }, REGISTRATION_ANSWER_MS);
    }

    @Override
    public void leaveGroups(List<String> idGroups) {
        final @Nullable String key = actionKey(modelKeyPrivateUser::getKeyDisconnectGroup);
        if (!isOpen() || key == null || idGroups.isEmpty()) return;
        send(enumWs.notificationDisconnectToGroups, new ArrayList<>(idGroups), key);
    }

    @Override
    public void subscribeAlerts(boolean receiveWeak, Set<String> declined) {
        final @Nullable modelKeyPrivateUser keys = host.keys();
        if (!isOpen() || keys == null) return;
        writer.execute(() -> {
            for (enumAlertType type : enumAlertType.values()) {
                if (type.level() != enumAlertType.Level.weak) continue;
                final boolean receive = HeraldCatalogue.receives(type, receiveWeak, declined);
                try {
                    wire.alertSubscription(type, receive, keys);
                } catch (Exception e) {
                    warn("abonnement " + type + " : " + e);
                }
            }
        });
    }

    @Override
    public void announceGroup(modelGroup group) {
        if (!isOpen()) return;
        send(enumWs.notificationNewGroupWs, group, null);
    }

    @Override
    public void report(@Nullable Object report) {
        if (report == null) return;
        final @Nullable String key = actionKey(modelKeyPrivateUser::getKeySignal);
        if (!isOpen() || key == null) {
            waitForKey(() -> report(report));
            return;
        }
        send(enumWs.notificationReportWs, report, key);
    }

    @Override
    public void updateUser(@Nullable modelUserUpdate update) {
        if (update == null || update.getKeyForUpdate() == null) return;
        final @Nullable String key = actionKey(modelKeyPrivateUser::getKeyUpdate);
        if (!isOpen() || key == null) {
            waitForKey(() -> updateUser(update));
            return;
        }
        send(enumWs.notificationUpdateUser, update, null);
    }

    @Override
    public boolean message(@Nullable modelMessageGroup message) {
        if (!isOpen() || message == null || message.getIdGroup() == null
                || message.getKeyMessage() == null || !host.groupReady(message.getIdGroup())) return false;
        send(enumWs.notificationMessageWs, message, null);
        return true;
    }

    @Override
    public void privateGroupAction(@Nullable modelRequestGroupUserWs request) {
        if (!isOpen() || request == null || request.getIdGroup() == null
                || request.getKeyRequestGroupUserWs() == null) return;
        send(enumWs.notificationActionSpecialGroupWs, request, null);
    }

    @Override
    public void requestUsers(@Nullable modelUserRegistered registered) {
        if (registered == null || registered.getKeyUserRegistered() == null) return;
        // HiF requires the requester to be the account of the session: the caller does not decide it
        final @Nullable String current = host.account();
        if (current == null || current.isEmpty()) return;
        registered.setIdUserRegistered(current);

        final @Nullable String key = actionKey(modelKeyPrivateUser::getKeyRegisteredUser);
        if (!isOpen() || key == null) {
            waitForKey(() -> requestUsers(registered));
            return;
        }
        send(enumWs.registeredUserWs, registered, null);
    }

    /** The send itself, off the caller's thread and in the order asked. */
    private void send(enumWs flag, @Nullable Object model, @Nullable String actionKey) {
        writer.execute(() -> {
            try {
                if (wire.send(flag, model, actionKey)) return;
                // a Shrine's stream stays: its own end comes through onClose and is tried again
                if (shrine != null) warn("envoi " + flag + " refusé : le flux est fermé");
                else disconnect("TempleSession.send");
            } catch (Exception e) {
                warn("envoi " + flag + " : " + e);
            }
        });
    }

    /** Keeps a send that cannot leave now, until the session key comes. */
    private void waitForKey(Runnable send) {
        if (pendingSends.size() < PENDING_MAX) pendingSends.add(send);
    }

    /**
     * Plays the waiting sends again — at most those waiting at the call: a send that still finds the key missing goes
     * back in the queue, it must not spin the loop.
     */
    private void flushPendingSends() {
        for (int remaining = pendingSends.size(); remaining > 0; remaining--) {
            final @Nullable Runnable send = pendingSends.poll();
            if (send == null) break;
            try {
                send.run();
            } catch (Exception e) {
                warn("envoi en attente : " + e);
            }
        }
    }

    /** A functional key read in the session keys, if they came. */
    private @Nullable String actionKey(Function<modelKeyPrivateUser, @Nullable String> reader) {
        final @Nullable modelKeyPrivateUser keys = host.keys();
        return keys != null ? reader.apply(keys) : null;
    }

    // =====================================================================
    // The ends of the stream
    // =====================================================================

    /** Runs a callback of the stream's thread, catching what it throws: an exception would kill the stream. */
    private void safely(String callback, Runnable body) {
        host.onStreamThread(true);
        try {
            body.run();
        } catch (Exception e) {
            Journals.error(journal, tag, prefix + callback + " : " + e, e);
        } finally {
            host.onStreamThread(false);
        }
    }

    /** Announces the end of the stream to the service, the bubble and the screens. */
    private void notifyExit(enumWs flag) {
        // the sends kept aimed at the session that just fell
        pendingSends.clear();
        try {
            host.ended(flag);
        } finally {
            // the automatic closing must fall even if a listener failed
            removeAutoClosing();
        }
    }

    /**
     * The close codes that say « come back later »: 1001 (the server goes away), 1011 (internal error), 1012
     * (restart), 1013 (try again later). The others — among them 1000, which the server uses for a revoked session or
     * a logout — are final.
     */
    static boolean isTransient(int code) {
        return code == 1001 || code == 1011 || code == 1012 || code == 1013;
    }

    /**
     * Opens the stream again right away after T7 renewed its session (defect D7): no end is announced, the services,
     * the bubble and the sends waiting for the key stay in place.
     *
     * @return false when the close is not T7's renewal, when the reopen was already used since the stream was last
     * established, or when no account is open: the close then goes the ordinary way
     */
    private boolean reopenAfterRenewal(int code, @Nullable String reason) {
        if (!RenewedReopen.isRenewal(code, reason)) return false;
        final @Nullable String idUser = host.account();
        final @Nullable String idMachine = host.device();
        if (idUser == null || idUser.isEmpty() || idMachine == null || idMachine.isEmpty()) return false;
        if (!renewedReopen.claim(code, reason)) {
            info("session renouvelée une seconde fois avant l'ouverture : traitée comme une perte");
            return false;
        }
        info("session renouvelée par T7 : flux rouvert tout de suite, sans annonce");
        // HiF accepted the handshake before closing it: the stream was marked open
        host.streamOpen(false);
        openStream(idUser, idMachine);
        return true;
    }

    /**
     * The stream is lost. If it worked, a reconnection is scheduled; the loss is announced (failure sound, error
     * screens, services closed by the screen) once per series: the attempts that fail afterwards stay silent.
     *
     * @param teardown true to close the services too, as an announced close does
     */
    private void streamLost(enumWs flag, boolean teardown) {
        host.streamOpen(false);
        final boolean retrying = reconnector.lost(host.bubbleListening());
        lossRetried = retrying;
        // defect D7 (tests of 2026-11-25): whether T7 retries, and how far it is, must be readable in Logcat
        if (!retrying) {
            info("perte définitive : aucune reconnexion ne suivra");
        } else if (shrine == null && reconnector.attempts() > Reconnection.MAX_ATTEMPTS) {
            info("perte : la série rapide de " + Reconnection.MAX_ATTEMPTS + " tentatives est passée, T7 réessaie "
                    + "toutes les " + com.projectt48.T7.internal.net.reconnection.slowRetryMs() / 1000 + " s");
        } else {
            info("perte : T7 réessaie, tentative " + attemptText() + " programmée");
        }
        if (retrying && !reconnector.claimAnnouncement()) {
            pendingSends.clear();
            removeAutoClosing();
            return;
        }
        notifyExit(flag);
        if (!teardown) return;
        if (retrying) {
            // bug of 2026-12-06: the services were closed here, so each try had to start them again, which Android
            // refuses to an application in the background; the series then waited for a change of network. A loss T7
            // tries again keeps them, as the loss on error always did
            info("perte réessayée : les services restent en place, la tentative rouvre le flux");
            return;
        }
        disconnect("TempleSession.streamLost");
    }

    /** Said once per series of failed attempts; quiet afterwards, but the stream state follows. */
    private boolean announceAway() {
        host.streamOpen(false);
        if (!reconnector.claimAnnouncement()) {
            pendingSends.clear();
            removeAutoClosing();
            return false;
        }
        return true;
    }

    /** The attempt number, out of the most for the Sanctuary; a Shrine tries for as long as it is wanted. */
    private String attemptText() {
        final int attempts = reconnector.attempts();
        if (shrine != null) return String.valueOf(attempts);
        return attempts <= Reconnection.MAX_ATTEMPTS ? attempts + "/" + Reconnection.MAX_ATTEMPTS
                : attempts + " (après la série rapide)";
    }

    private void info(String message) {
        Journals.info(journal, tag, prefix + message);
    }

    private void warn(String message) {
        Journals.warn(journal, tag, prefix + message, null);
    }

    // =====================================================================
    // The stream's callbacks
    // =====================================================================

    /**
     * What the session does of each event of one stream; the content goes to the {@link TempleListener}.
     *
     * <p>Called from the transport's thread: each callback catches and journals what it throws.
     */
    final class Connection implements streamListener {

        @Override
        public void onOpen() {
            // a stream replaced meanwhile says nothing of the current one
            if (active != this) return;
            safely("onOpen", () -> {
                host.keys(null);
                host.streamOpen(true);
                host.opened();
            });
        }

        /**
         * HiF greeted a numbered connection (the resume, HiF 2.0.0-beta-36, T7 1.0.22). T7 already sent again what HiF
         * had not received, and the frames missed during the cut follow.
         */
        @Override
        public void onResume(boolean resumed) {
            if (active != this) return;
            info(resumed ? "flux repris là où il s'était arrêté" : "flux neuf : tout est relu");
            safely("onResume", () -> listener.onResume(resumed));
        }

        /**
         * The session key. Its arrival lifts the automatic closing: the stream is useful. It is also the moment the
         * service may announce « connecté », and the sends that only waited for the key leave.
         */
        @Override
        public void onPrivateKey(modelKeyPrivateUser privateKey) {
            // the key of a replaced stream would sign the sends of the new one: the server would refuse them all
            if (active != this) return;
            safely("onPrivateKey", () -> {
                removeAutoClosing();
                // the stream is established: a later renewal of its session may reopen it at once again (defect D7)
                renewedReopen.reset();
                // the keys came: a refusal of the key lock is over
                keyLock.recovered();

                // the server renews the key during the session, every 24 h: the stored key is replaced, the stream
                // stays open, and the service does not announce a second « connexion ». onOpen erased the key: a key
                // already there is therefore a renewal.
                final @Nullable modelKeyPrivateUser previous = host.keys();
                final boolean renewal = previous != null && previous.getKeyRegisteredUser() != null;

                host.keys(privateKey);
                final Reconnection.@Nullable Recovery recovery = renewal ? null : reconnector.established();
                if (!renewal && lossRetried) info("reconnexion réussie");
                if (!renewal) lossRetried = false;
                host.keysArrived(renewal);
                flushPendingSends();
                host.established(recovery != null && recovery.afterLoss() && recovery.restore());
            });
        }

        @Override
        public void onAlert(modelAlert alert) {
            safely("onAlert", () -> listener.onAlert(alert));
        }

        @Override
        public void onNewGroup(modelGroup group) {
            safely("onNewGroup", () -> listener.onNewGroup(group));
        }

        @Override
        public void onRegisteredGroups(modelRegisteredGroupsWs registered) {
            if (active != this) return;
            safely("onRegisteredGroups", () -> {
                registrations.answered();
                removeAutoClosing();
                listener.onRegisteredGroups(registered);
            });
        }

        @Override
        public void onUserRemoved(modelRemovedUserForGroupWs removed) {
            safely("onUserRemoved", () -> {
                removeAutoClosing();
                listener.onUserRemoved(removed);
            });
        }

        @Override
        public void onRegisteredUsers(List<modelUserWs> users) {
            safely("onRegisteredUsers", () -> listener.onRegisteredUsers(users));
        }

        @Override
        public void onMessage(enumWs flag, modelMessageWs message) {
            safely("onMessage", () -> listener.onMessage(flag, message));
        }

        @Override
        public void onMessageDeleted(modelDeletedWs deleted) {
            safely("onMessageDeleted", () -> listener.onMessageDeleted(deleted));
        }

        @Override
        public void onGroupDeleted(modelDeletedWs deleted) {
            safely("onGroupDeleted", () -> listener.onGroupDeleted(deleted));
        }

        @Override
        public void onUserUpdate(modelUserUpdate update) {
            safely("onUserUpdate", () -> listener.onUserUpdate(update));
        }

        @Override
        public void onReport(modelReportedWsResponse report) {
            safely("onReport", () -> listener.onReport(report));
        }

        @Override
        public void onPrivateGroupAction(modelRequestGroupUserWs request) {
            if (active != this) return;
            safely("onPrivateGroupAction", () -> listener.onPrivateGroupAction(request));
        }

        @Override
        public void onUnknownEvent(enumWs flag, modelInfoWs header, @Nullable String payload) {
            safely("onUnknownEvent", () -> listener.onUnknownEvent(flag, header, payload));
        }

        /**
         * HiF refused the session and T7 could not open it again (renewal token missing or refused): nothing left to
         * try, the user must log in again.
         */
        @Override
        public void onSessionLost() {
            if (active != this) return;
            safely("onSessionLost", () -> {
                lossRetried = false;
                reconnector.stop();
                host.streamOpen(false);
                notifyExit(enumWs.failureExitWs);
                host.sessionLost();
            });
        }

        /** The stream closed. */
        @Override
        public void onClose(int code, String reason) {
            // defect D4 (2026-11-23): every end of stream is journaled with HiF's code and reason
            info("fin du flux : code " + code + " « " + reason + " »" + (active != this ? " (flux remplacé)" : ""));
            // the late close of a stream already replaced does not concern the current one
            if (active != this) return;

            safely("onClose", () -> closed(code, reason));
        }

        private void closed(int code, @Nullable String reason) {
            // T7 renewed the session HiF refused, a token from before a restart of HiF (defect D7 of the tests of
            // 2026-11-24): the stream opens again at once with the new token, nothing announced, nothing stopped
            if (reopenAfterRenewal(code, reason)) return;
            // a full or overloaded HiF (capacity, HiF beta-34): said once, then tried again on the timer, even a
            // first stream, which an ordinary loss does not retry
            if (capacity.refusedStream(code, reason)) {
                host.capacityRefused(reason);
                reconnector.refusedForNow(host.bubbleListening());
                // T7 tries again: the screens say so, and the services stay for the tries (bug of 2026-12-06)
                lossRetried = true;
                if (!announceAway()) return;
                notifyExit(enumWs.normalExitWs);
                return;
            }
            // HiF refuses this version (HiF APRES-TESTS.md §13): final, the update screen takes over
            if (obsolete.refusedStream(code, reason)) {
                lossRetried = false;
                reconnector.stop();
                host.streamOpen(false);
                notifyExit(enumWs.normalExitWs);
                disconnect("TempleSession.onClose");
                host.obsolete();
                return;
            }
            // the account is excluded from this HiF (HiF UNDERGROUND.md §6.1): final, a new session would be refused
            // too; the host offers the login, where the client says until when
            if (ExclusionWatch.closed(code, reason) >= 0) {
                lossRetried = false;
                reconnector.stop();
                host.streamOpen(false);
                notifyExit(enumWs.normalExitWs);
                disconnect("TempleSession.onClose");
                host.sessionLost();
                return;
            }
            // HiF under maintenance (emergency mode or its administration): tried again every minute at most for as
            // long as it lasts, said once like the capacity
            if (code == 1013 && maintenance.REASON.equals(reason)) {
                reconnector.serverAway(wire.retryAfterMs(), host.bubbleListening());
                // T7 tries again: the screens say so (they closed the stream for good when they saw no retry), and
                // the services stay for the tries (bug of 2026-12-06)
                lossRetried = true;
                if (!announceAway()) return;
                notifyExit(enumWs.normalExitWs);
                return;
            }
            // the key lock (HiF beta-83): the keys of the account are unavailable or a key did not match; the stream
            // reopens by itself and receives the stored keys, the state button says why, once
            if (KeyLock.refusedStream(code, reason)) {
                host.keysRefused(keyLock.refused());
                streamLost(enumWs.failureExitWs, true);
                return;
            }
            // the server that stops or restarts says « come back later »: the stream opens again
            if (isTransient(code)) {
                streamLost(enumWs.normalExitWs, true);
                return;
            }
            // a Shrine's stream opens again after any other end, as T8's InstanceStreams did
            if (shrine != null) {
                streamLost(enumWs.normalExitWs, false);
                return;
            }
            // The server also closes the streams opened with a revoked token (logout from another device): whatever
            // its code, it is a normal end, without error. Done here, it also covers the case without screen, where
            // the key and the groups of a dead session stayed in place.
            lossRetried = false;
            reconnector.stop();
            host.streamOpen(false);
            notifyExit(enumWs.normalExitWs);
            disconnect("TempleSession.onClose");
        }

        @Override
        public void onError(Throwable cause) {
            if (active != this) return;
            safely("onError", () -> {
                // An unreadable message (malformed payload, flag unknown to this T6) also comes through onError, and T7
                // then keeps the stream open to hear what follows. Marking it closed cut the application from a live
                // stream: no send any more, the bubble in failure, and no reconnection since nothing was lost.
                if (wire.isOpen()) {
                    warn("message illisible ignoré, le flux reste ouvert : " + cause);
                    return;
                }
                info("flux perdu sur erreur : " + cause);
                streamLost(enumWs.failureExitWs, false);
            });
        }
    }
}
