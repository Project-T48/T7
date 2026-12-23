package com.projectt48.T7.identity;

import com.projectt48.T7.host.Journal;
import com.projectt48.T7.host.Store;
import com.projectt48.T7.internal.identity.ExodusRun;
import com.projectt48.T7.records.migrationExport;
import com.projectt48.T7.records.result;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.function.Function;

/**
 * The Exodus, the normal migration carried by the client (HiF IDENTITY.md §5.4; owner, 2026-11-16): the six steps of
 * the pages {@code /change-server/leave} and {@code /change-server/arrive}, the documents going from one server to the
 * other through the phone instead of files, and the one-time code passed by the client itself.
 *
 * <ol>
 *   <li>{@link Step#IDENTITY}: the old master gives the identity file;</li>
 *   <li>{@link Step#TOKEN}: the new server checks it and gives its token;</li>
 *   <li>{@link Step#EXPORT}: the old master checks the password and gives the export and its code;</li>
 *   <li>{@link Step#RECEIPT}: the new server creates the account with the new password and gives its receipt;</li>
 *   <li>{@link Step#MOVE}: the old master signs the move, becomes a secondary and closes its sessions;</li>
 *   <li>{@link Step#COMPLETE}: the new server takes the move and becomes the master.</li>
 * </ol>
 *
 * <p>Nothing is final before step 5: a failure there leaves the old master as it was, and the next attempt starts
 * again from step 1 (each server replaces its migration in progress). The receipt of step 4 is kept in the host's store
 * ({@link #STORE_KEY}) just before step 5, whose answer may be lost after the old master let go; from step 5 the move
 * is kept in its place, and only step 6 is attempted until the new server takes it ({@link #resume}).
 *
 * <p>Every call blocks: the host runs them on a thread of its own.
 *
 * <p>T8 {@code identity.MigrationFlow} before phase 2 of HiF T8-VERS-T7.md.
 */
public interface ExodusFlow {

    /**
     * The key in the host's {@link Store} (JSON) of what the Exodus keeps: the receipt of the new server just before
     * step 5, then the signed move between steps 5 and 6.
     */
    String STORE_KEY = "exodus";

    enum Step {IDENTITY, TOKEN, EXPORT, RECEIPT, MOVE, COMPLETE}

    /** The current master, through this phone's session. */
    interface OldMaster {
        result<List<String>> leaveIdentity();

        /** @param otp the six-digit code of an account with a second factor, {@code null} without one */
        result<migrationExport> leave(List<String> token, String password, @Nullable String otp);

        result<List<String>> depart(List<String> receipt);

        /**
         * Step 5 asked again without a session (HiF IDENTITY.md §5.7): once it signed the move the old master erased
         * the account, so when its answer was lost on the way the same receipt gives the same move.
         */
        result<List<String>> departed(List<String> receipt);
    }

    /** The new server, without session. */
    interface NewServer {
        /** @param acceptExclusion as for {@code identity.arrive} */
        result<List<String>> arrive(List<String> identityFile, boolean acceptExclusion);

        result<List<String>> receive(List<String> export, String code, String password);

        result<String> complete(List<String> move);
    }

    /** What the screen follows. */
    interface Progress {
        void step(Step step);

        void failed(Step step, @Nullable String reason);

        /** The new server is the account's master; {@code server} is its address. */
        void done(String server);
    }

    /**
     * @param servers the new server of an address, a client of its own without session
     * @param store   where the signed move waits for the new server
     */
    static ExodusFlow create(OldMaster oldMaster, Function<String, NewServer> servers, Store store, Journal journal) {
        return new ExodusRun(oldMaster, servers, store, journal);
    }

    /** A move kept from an earlier attempt, if any: then only the last step is left, to that server. */
    @Nullable ExodusMove pending();

    /**
     * Runs the Exodus to {@code newServer}; blocks. With a move already kept, only finishes that one (whatever
     * {@code newServer} says: the old master already let the account go to that server).
     */
    void run(String newServer, String password, String newPassword, Progress progress);

    /** The same, with the second-factor code of an account that has one (asked again by HiF at step 3). */
    void run(String newServer, String password, @Nullable String otp, String newPassword, Progress progress);

    /**
     * The same, for an account of the 13th circle that agreed to be excluded by the new server until the end of its tier:
     * without that agreement step 2 fails with {@code identity.EXCLUDED} and nothing has left the old master.
     */
    void run(String newServer, String password, @Nullable String otp, String newPassword, boolean acceptExclusion,
             Progress progress);

    /** Step 6 only: the kept move to its server. */
    void finish(ExodusMove move, Progress progress);

    /**
     * The server of what an earlier attempt kept, if anything: the move (step 6 left), or the receipt of the new
     * server when the answer of step 5 was lost (step 5 asked again, then step 6). {@code null} when nothing is kept:
     * the next attempt starts from step 1 (review of 2026-12-08).
     */
    @Nullable String keptServer();

    /**
     * Carries again what an earlier attempt kept, without the form: step 5 with the kept receipt then step 6, or step
     * 6 with the kept move; blocks. {@code false}, and nothing told to {@code progress}, when nothing is kept.
     */
    boolean resume(Progress progress);
}
