package com.projectt48.T7.identity;

import com.projectt48.T7.internal.identity.CrossingRun;
import com.projectt48.T7.records.identityEntry;
import com.projectt48.T7.records.identityHeld;
import com.projectt48.T7.records.result;
import com.projectt48.T7.records.serverCard;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.function.Function;

/**
 * The Crossing, entering a Narthex (a secondary Temple) from the client (HiF IDENTITY.md §5.2; owner, 2026-11-16): a
 * visit, one server after the other, nothing left open. The account stays on its master; the client shows what the
 * other server holds for it.
 *
 * <ol>
 *   <li>{@link Step#CHECK}: the account works on this server and this server is its master;</li>
 *   <li>{@link Step#CARD}: the other server answers and gives its public address and its key;</li>
 *   <li>{@link Step#TICKET}: the master gives the entry bundle for that address (one minute, one use);</li>
 *   <li>{@link Step#ENTER}: the other server checks it and opens a session, held in memory only;</li>
 *   <li>{@link Step#READ}: the account's points there (a failure leaves them unknown, the visit still counts);</li>
 *   <li>{@link Step#CLOSE}: the session there is closed (a failure leaves it to die by itself).</li>
 * </ol>
 *
 * <p>Each visit asks a fresh ticket and leaves nothing behind: the client never keeps two sessions at once.
 *
 * <p>T8 {@code identity.EntryFlow} before phase 2 of HiF T8-VERS-T7.md.
 */
public interface CrossingFlow {

    enum Step {CHECK, CARD, TICKET, ENTER, READ, CLOSE}

    /** Refused before any call to the master: the other server's card has no key, it cannot take an identity. */
    String NO_KEY = "noKey";
    /** Refused: the other server has no public address yet (its identity setting is missing). */
    String NO_ORIGIN = "identity";
    /** Refused: the other server is the one this phone is on. */
    String SELF = "self";

    /** The account's master, through this phone's session. */
    interface Master {
        result<identityHeld> held();

        /**
         * @param major the major version of the other server, read on its card: the master never shares the identity
         *              with another major version (owner, 2026-11-16)
         */
        result<List<String>> ticket(String aud, int major);

        /** The address of this server, to refuse a visit to itself. */
        String address();
    }

    /** The other server, through a client of its own whose session lives in memory for this visit only. */
    interface Secondary {
        result<serverCard> card();

        result<identityEntry> enter(List<String> bundle);

        result<Double> points(String idUser);

        /** Closes the session the entry opened. */
        result<Boolean> close();
    }

    /** What the screen follows. */
    interface Progress {
        void step(Step step);

        void failed(Step step, @Nullable String reason);

        void done(Visit visit);
    }

    /**
     * What the visit saw.
     *
     * @param server      the other server's public address
     * @param fingerprint its key, as the user reads it
     * @param entry       what it holds for the identity (circle received, master, version, unverified)
     * @param points      the account's points there; {@code null} when they could not be read
     */
    record Visit(String server, String fingerprint, identityEntry entry, @Nullable Double points) {
    }

    /**
     * @param servers   the other server of an address, a client of its own whose session lives in memory
     * @param authority the authority of an address (« hôte[:port] »), to compare two ways of writing it
     */
    static CrossingFlow create(Master master, Function<String, Secondary> servers,
                               Function<String, @Nullable String> authority) {
        return new CrossingRun(master, servers, authority);
    }

    /** Visits {@code server} (an address already checked); blocks. */
    void run(String server, Progress progress);
}
