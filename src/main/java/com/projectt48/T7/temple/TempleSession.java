package com.projectt48.T7.temple;

import com.projectt48.T6.enums.enumWs;
import com.projectt48.T6.model.modelGroup;
import com.projectt48.T6.model.modelKeyPrivateUser;
import com.projectt48.T6.model.modelMessageGroup;
import com.projectt48.T6.model.modelRequestGroupUserWs;
import com.projectt48.T6.model.modelUserRegistered;
import com.projectt48.T6.model.modelUserUpdate;
import com.projectt48.T7.api.clientT7;
import com.projectt48.T7.host.Clock;
import com.projectt48.T7.host.Journal;
import com.projectt48.T7.internal.temple.TempleCore;
import com.projectt48.T7.net.Reconnection;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Set;
import java.util.concurrent.Executor;
import java.util.function.Supplier;

/**
 * The stream of one Temple and its life (HiF T8-VERS-T7.md, phase 3): opening it, waiting for its session key,
 * closing it when the key does not come, keeping the sends that wait for the key, registering the groups and
 * watching HiF's answer, reopening after T7 renewed the session, reading each end of the stream (a loss tried again,
 * a full or away Temple, a refused version, the key lock, a final end) and the reconnection that follows.
 *
 * <p>What the stream brings goes to a {@link TempleListener}; what only the host can do (its services, its screens,
 * where it keeps the keys) goes through {@link Host}.
 *
 * <p>Thread-safe: the screens, the services and the stream's thread call it at once. The sends leave on the host's
 * {@code writer}, one after the other, in the order asked; the opening and the closing go the same way, so a close
 * asked just before an opening cannot undo it.
 *
 * <p>Logcat: the tag {@link #TAG} of T8's {@code webSocketHiF} before phase 3, and {@code T8Login} for the key lock.
 */
public interface TempleSession {

    /** The tag of the stream's journal (T8 {@code webSocketHiF} before phase 3). */
    String TAG = "webSocketHiF";

    /** How long a new stream waits for its session key before it closes: without it nothing may be sent. */
    long KEY_WAIT_MS = 30_000;

    /** How long HiF has to answer a registration of groups before it is sent again, once (defect D10). */
    long REGISTRATION_ANSWER_MS = 30_000;

    /** The most sends kept while the session key is missing; they leave when it comes, they go with the stream. */
    int PENDING_MAX = 32;

    /** What only the host can do. Called on T7's threads (the stream's, the writer, the timers). */
    interface Host {

        /** The account the stream opens for; {@code null} or empty when the device has no account any more. */
        @Nullable String account();

        /** The installation (HiF keeps one stream per device); {@code null} or empty when unknown. */
        @Nullable String device();

        /** What the stream announces as its version (HiF refuses a client older than its minimum). */
        String version();

        /** Whether the stream is open, as the host's screens read it. */
        boolean streamOpen();

        void streamOpen(boolean open);

        /** The session keys HiF gave on this stream, as the host keeps them; {@code null} before. */
        @Nullable modelKeyPrivateUser keys();

        /** Keeps the session keys; {@code null} forgets them. */
        void keys(@Nullable modelKeyPrivateUser keys);

        /** Whether the service of the stream listens: an automatic attempt then only opens a new stream. */
        boolean serviceListening();

        /**
         * Starts the service of the stream for an automatic attempt; it opens the stream itself.
         *
         * @throws RuntimeException when the system refuses: only a return of the network tries again
         */
        void startService();

        /** Whether the bubble (the service of the groups) listens: a reconnection then asks its content again. */
        boolean bubbleListening();

        /** The stream is open, its session key not yet come. */
        void opened();

        /**
         * The session key came, before the sends that waited for it leave.
         *
         * @param renewal true when HiF renewed the keys of a stream already established (every 24 h): nothing to
         *                announce again
         */
        void keysArrived(boolean renewal);

        /**
         * The stream is established and the waiting sends left.
         *
         * @param restoreGroups true after a loss when the bubble listened: the groups registered on the old stream
         *                      are not on the new one, the bubble must ask them again
         */
        void established(boolean restoreGroups);

        /** The end of the stream, told to the service, the bubble and the screens. */
        void ended(enumWs flag);

        /** The stream closes: the bubble leaves its groups (while the stream still carries it) and stops. */
        void closing();

        /** The stream closed: what only made sense open goes (the groups connected), the service stops. */
        void closed();

        /** HiF refused the stream for its capacity (full or overloaded); tried again later. */
        void capacityRefused(@Nullable String reason);

        /** HiF refuses this version: final, the update screen takes over. */
        void obsolete();

        /** HiF refused the session and T7 could not open it again: the user must log in again. */
        void sessionLost();

        /**
         * HiF refused the stream because the keys of the account are unavailable (the key lock); the stream opens
         * again by itself.
         *
         * @param tell true the first time since the keys last came: the user reads it once, not at each try
         */
        void keysRefused(boolean tell);

        /** Whether a message may leave in this group (connected, its common key known). */
        boolean groupReady(String idGroup);

        /** Called around each callback of the stream's thread ({@code true} on entering, {@code false} on leaving). */
        default void onStreamThread(boolean entering) {
        }
    }

    /**
     * @param client  the client of the Temple, read at each use (the host may build a new one)
     * @param writer  one thread for the stream: the sends, the opening and the closing, in order
     * @param watch   the device's network, for the reconnection
     */
    static TempleSession create(Supplier<clientT7> client, Host host, TempleListener listener, Executor writer,
                                Clock clock, Journal journal, Reconnection.NetworkWatch watch) {
        return new TempleCore(client, host, listener, writer, clock, journal, watch);
    }

    // ---- the life of the stream ----

    /** Whether the stream is open. */
    boolean isOpen();

    /** True while T7 tries again a stream that was lost: the loss is not an end, nothing must close it (D7). */
    boolean isRetrying();

    /** True while HiF refuses the stream for the keys of the account (the key lock). */
    boolean keysRefused();

    /**
     * Opens the stream for the account, unless it is open. Asked by the user (or the service started by hand), it
     * starts the count of attempts again; asked by an automatic attempt, it keeps it.
     */
    void connect(String idUser, String idMachine);

    /** Closes the stream for good: no reconnection follows (logout, session lost, stop from the notification). */
    void stop();

    /** Opens the stream again at once, services and bubble in place (« Relancer le service »). */
    void restart();

    /**
     * Closes the stream and forgets what only made sense open; a reconnection may still follow a loss.
     *
     * @param from who asked, for the journal
     */
    void disconnect(String from);

    // ---- the sends ----

    /**
     * Registers groups; waits for the session key when it is missing. HiF's answer is watched: without answer the
     * registration is sent again once, then only journaled, and the stream stays open (D10). An empty list is not
     * sent (HiF answers nothing to it).
     *
     * @param from who asked, for the journal
     */
    void register(@Nullable List<modelGroup> groups, String from);

    /** Leaves groups; nothing without an open stream (HiF removes by itself an account whose stream drops). */
    void leaveGroups(List<String> idGroups);

    /**
     * Tells HiF which weak alerts this session receives: all when {@code receiveWeak}, but those declined; none
     * otherwise. Strong alerts always come.
     */
    void subscribeAlerts(boolean receiveWeak, Set<String> declined);

    /** Announces a new group. */
    void announceGroup(modelGroup group);

    /** Reports an account, a group or a media; waits for the session key. */
    void report(@Nullable Object report);

    /** Spreads a change of profile to the other sessions; waits for the session key. */
    void updateUser(@Nullable modelUserUpdate update);

    /**
     * Sends a message in a group.
     *
     * @return false when it cannot leave now (stream closed, group not ready, key missing): the Limbo relays it
     */
    boolean message(@Nullable modelMessageGroup message);

    /** Asks an action on a private group (invitation, ban). */
    void privateGroupAction(@Nullable modelRequestGroupUserWs request);

    /** Asks public profiles, the account being the requester; waits for the session key. */
    void requestUsers(@Nullable modelUserRegistered registered);
}
