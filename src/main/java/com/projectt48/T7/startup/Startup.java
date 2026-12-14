package com.projectt48.T7.startup;

import com.projectt48.T6.enums.enumGroupContent;
import com.projectt48.T6.enums.enumRefModuleVersion;
import com.projectt48.T6.model.modelNew;
import com.projectt48.T6.model.modelReportedUser;
import com.projectt48.T6.model.modelVersionModule;
import com.projectt48.T7.account.AccountState;
import com.projectt48.T7.api.clientT7;
import com.projectt48.T7.host.Journal;
import com.projectt48.T7.internal.startup.StartupRun;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Set;

/**
 * The loading that comes before the client opens (HiF T8-VERS-T7.md, phase 7): the versions of the Temple (a client
 * older than its minimum loads nothing else), the contents it switched off, the circles and the news when their version
 * changed, then — with an account, its session and its profile — the reported accounts, the points and the rights, and
 * the groups sorted by type. One blocking sequence, in the order it reads: never on the host's display thread.
 *
 * <p>What the client keeps and starts goes through {@link Host}; how it ended comes back as a {@link StartupResult}: a
 * step that failed because the Temple no longer knows the session leads to the login, not to the error window.
 *
 * <p>T8 {@code fonctionFirstActivityCallNetwork} (its sequence) and {@code sessionExpiry.isSessionLost} before phase 7.
 */
public interface Startup {

    /** The tag of the startup's journal (T8 {@code fonctionFirstActivityCallNetwork} before phase 7). */
    String TAG = "firstCall";

    /** What only the host can do: keep what was read, tell the loading screen, start its stream. */
    interface Host {

        /** The module this client reads the news of. */
        enumRefModuleVersion module();

        /** What the sequence reads now, for the loading screen. */
        void progress(StartupProgress progress);

        /** The versions the Temple announces, kept as they are. */
        void serverVersions(modelVersionModule versions);

        /** The version of this client, as the host knows it (compared with the Temple's minimum). */
        int clientVersion();

        /** The version of the circles kept; 0 when none. */
        int circlesVersion();

        /** The version of the news kept; 0 when none. */
        int newsVersion();

        /** The contents the Temple switched off for everyone (the map first). */
        void disabledContents(Set<enumGroupContent> off);

        /**
         * The state of the Temple's ephemeral groups (HiF beta-106): {@code on}, or why a new group or member is
         * refused now — {@code disabled} (hide them), {@code port}, {@code relay} ({@link com.projectt48.T7.records.instanceContents}).
         */
        default void meshState(String state) {
        }

        /**
         * The state of the Temple's conversations between two accounts (HiF beta-110, CONVERSATIONS.md): {@code on},
         * or {@code disabled} (hide « Écrire »; a HiF that does not know them says {@code disabled}).
         */
        default void conversationState(String state) {
        }

        /**
         * The longest voice note the Temple (the master HiF) sets for its accounts, in seconds (HiF beta-131, FORMATS.md
         * step 3); a HiF that does not say it gives {@link com.projectt48.T7.records.instanceContents#VOICE_NOTE_SECONDS}.
         */
        default void voiceNoteSeconds(int seconds) {
        }

        /**
         * The longest short loop and the longest a slideshow photo stays, in seconds, as the Temple sets them (HiF
         * beta-133); a HiF that does not say them gives 6 and 8.
         */
        default void mediaFormatSeconds(int shortLoopSeconds, int slideSeconds) {
        }

        /** The limits of the events and surveys the Temple applies (HiF beta-136), for the host to check before sending. */
        default void contentLimits(com.projectt48.T7.records.contentLimits limits) {
        }

        /** Keeps the version of the circles just kept in the {@link AccountState} (phase 8). */
        void circlesVersion(int version);

        /** Keeps the news and the version they come with. */
        void news(List<modelNew> news, int version);

        /** The account on the device; {@code null} or empty when none. */
        @Nullable String account();

        /**
         * Whether that account can go on without logging in: its profile is kept, its session too, and its stream
         * could be started (the host starts it here).
         */
        boolean resume(String idUser);

        /** The reported and banished accounts of the Temple. */
        void reported(List<modelReportedUser> reported);


        /** The groups, sorted as the tabs show them. */
        void groups(StartupGroups groups);
    }

    /**
     * @param account keeps the circles and the points read (phase 8); its rights are read once the points are (the
     *                points were just read: only the rights are left)
     */
    static Startup create(Host host, AccountState account, Journal journal) {
        return new StartupRun(host, account, journal);
    }

    /**
     * Whether a call failed because the Temple no longer knows the session: T7 erased its token, the host goes back to
     * the login and says why.
     */
    static boolean sessionLost(@Nullable String reason) {
        return StartupRun.sessionLost(reason);
    }

    /** Runs the sequence; blocks. */
    StartupResult run(clientT7 client);
}
