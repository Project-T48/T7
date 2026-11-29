package com.projectt48.T7.temple;

import com.projectt48.T6.model.modelGroup;
import com.projectt48.T6.model.modelKeyGroupUser;
import com.projectt48.T6.model.modelKeyPrivateUser;
import com.projectt48.T7.api.clientT7;
import com.projectt48.T7.host.Clock;
import com.projectt48.T7.host.Journal;
import com.projectt48.T7.internal.temple.TempleRegistry;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.concurrent.Executor;
import java.util.function.Function;

/**
 * The streams of the Shrines, the favourite instances (HiF T8-VERS-T7.md, phase 4; APRES-TESTS.md §20 and §21, owner,
 * 2026-11-17: « exactement le même fonctionnement que pour le maître »). One {@link TempleSession} per Shrine that gets
 * its stream, the same as the Sanctuary's, held from its opening until a wanted stop: its keys, the groups HiF connected
 * there and their keys, kept in memory for that server only.
 *
 * <p>What differs from the Sanctuary, as T8's {@code InstanceStreams} did it: a Shrine's stream opens only while the
 * host wants it (the foreground service runs, within what the circle allows), never closes on its own, and every end
 * that is not final by rule is tried again after {@link #RETRY_MS} — or when the Temple under maintenance says, within
 * {@link #AWAY_MIN_MS} and {@link #RETRY_MS}. A version refused by the Temple, or another server answering at its
 * address, ends it for good.
 *
 * <p>Thread-safe. The openings run on the host's {@code worker} (they may log in), the sends on its {@code writer}.
 *
 * <p>T8 {@code InstanceStreams} (its stream and its {@code Live}) before phase 4 of HiF T8-VERS-T7.md.
 */
public interface Temples {

    /** The tag of the Shrines' journal (T8 {@code InstanceStreams} before phase 4). */
    String TAG = "InstanceStreams";

    /** The wait before a Shrine's stream that ended, or could not open, is opened again. */
    long RETRY_MS = 60_000;

    /** The shortest wait before a Shrine under maintenance is tried again. */
    long AWAY_MIN_MS = 5_000;

    /** What only the host can do for the Shrines. Called on T7's threads (the worker, the stream's, the timers). */
    interface Host {

        /** The client of that Shrine, once {@link #ensureOpen} built it; {@code null} before. */
        @Nullable clientT7 client(String server);

        /**
         * Builds that Shrine's client from its visit and opens the account's session there when needed (it may log in).
         *
         * @return {@code null} when open, otherwise why not (a Shrine never visited included)
         */
        @Nullable String ensureOpen(String server);

        /** The account's id on that Shrine; {@code null} before its session opened. */
        @Nullable String account(String server);

        /** What the stream announces as its version (HiF refuses a client older than its minimum). */
        String version();

        /** The Shrines that get their stream now, in the order chosen. */
        List<String> wanted();

        /** A refusal of {@link #ensureOpen} that another try would not change: no stream for that Shrine. */
        boolean finalRefusal(@Nullable String reason);

        /** HiF refused the session there and T7 could not open it again: the next opening logs in again. */
        void sessionLost(String server);

        /**
         * The session keys came on that Shrine's stream.
         *
         * @param renewal true when HiF renewed the keys of a stream already established (every day): the groups stay
         *                connected, only the subscriptions are signed again
         */
        void keysArrived(String server, boolean renewal);
    }

    /**
     * @param listeners what each Shrine's stream brings goes to the listener given for its address, after T7 kept the
     *                  groups connected there
     * @param worker    where the openings run, one after the other (they may log in)
     * @param writer    where the sends leave, in the order asked
     */
    static Temples create(Host host, Function<String, TempleListener> listeners, Executor worker, Executor writer,
                          Clock clock, Journal journal) {
        return new TempleRegistry(host, listeners, worker, writer, clock, journal);
    }

    // ---- the streams wanted ----

    /**
     * Opens the streams of the Shrines the host wants, stops the others.
     *
     * @param device the installation (HiF keeps one stream per device); {@code null}: the one already known. Nothing
     *               opens before it is known.
     */
    void sync(@Nullable String device);

    /** Does that Shrine have its stream (wanted, open or about to open again)? */
    boolean live(String server);

    /** Stops that Shrine's stream, for good. */
    void stop(String server);

    /** Stops every Shrine's stream (the service stops, or the account signs out). */
    void stopAll();

    /** The session of that Shrine's stream, for its sends; {@code null} without stream. */
    @Nullable TempleSession session(String server);

    /** The Shrines whose stream is open, their keys received. */
    List<String> servers();

    // ---- what a Shrine's stream holds ----

    /** Is that Shrine's stream open, its keys received (its groups can be opened, whatever the Sanctuary's)? */
    boolean isOpen(String server);

    /** The account's session keys on that Shrine; {@code null} before they came. */
    @Nullable modelKeyPrivateUser keys(String server);

    /** Does the account follow that group there, connected by its stream? */
    boolean follows(String server, @Nullable String idGroup);

    /** The keys of a group connected there; {@code null} without the stream's keys or the group connected. */
    @Nullable modelKeyGroupUser groupKey(String server, String idGroup);

    /**
     * The groups HiF connected for the account there, in their order; {@code null} before the first registration of
     * the stream (nothing known yet).
     */
    @Nullable List<modelGroup> groups(String server);

    /** The name of a group followed there, as its last registration gave it; {@code null} when unknown. */
    @Nullable String groupName(String server, @Nullable String idGroup);

    /**
     * Connects on that Shrine's stream the followed groups it has not connected yet (one accepted since the stream
     * opened, or all of them after the keys came); their names are kept. Nothing without the stream's keys.
     */
    void connect(String server, List<modelGroup> followed);
}
