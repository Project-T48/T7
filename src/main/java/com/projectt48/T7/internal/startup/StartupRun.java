package com.projectt48.T7.internal.startup;

import com.projectt48.T6.enums.enumGroupContent;
import com.projectt48.T6.enums.enumRefModuleVersion;
import com.projectt48.T6.enums.enumTypeGroup;
import com.projectt48.T6.model.modelCircle;
import com.projectt48.T6.model.modelGroup;
import com.projectt48.T6.model.modelNew;
import com.projectt48.T6.model.modelReportedUser;
import com.projectt48.T6.model.modelVersionModule;
import com.projectt48.T7.account.AccountState;
import com.projectt48.T7.api.clientT7;
import com.projectt48.T7.host.Journal;
import com.projectt48.T7.internal.host.Journals;
import com.projectt48.T7.records.followedGroups;
import com.projectt48.T7.records.result;
import com.projectt48.T7.records.serverResponse;
import com.projectt48.T7.startup.Startup;
import com.projectt48.T7.startup.StartupGroups;
import com.projectt48.T7.startup.StartupProgress;
import com.projectt48.T7.startup.StartupResult;
import com.projectt48.T7.startup.StartupResult.Failure;
import com.projectt48.T7.startup.StartupResult.Kind;
import com.projectt48.T7.startup.StartupStep;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The {@link Startup}: the sequence of T8's {@code fonctionFirstActivityCallNetwork} before phase 7. */
public final class StartupRun implements Startup {

    /** As many most followed groups as the tabs show at startup. */
    static final int MOST_FOLLOWED = 10;

    /** The calls of the sequence: a client's, a fake in the tests. */
    interface Reader {
        result<modelVersionModule> versions();

        result<com.projectt48.T7.records.instanceContents> contents();

        result<List<modelCircle>> circles();

        result<List<modelNew>> news(enumRefModuleVersion module);

        result<List<modelReportedUser>> reported();

        result<Double> points(String idUser);

        result<List<modelGroup>> mostFollowed(int count);

        result<followedGroups> followedBy(String idUser);

        static Reader of(clientT7 client) {
            return new Reader() {
                @Override
                public result<modelVersionModule> versions() {
                    return client.server().versions();
                }

                @Override
                public result<com.projectt48.T7.records.instanceContents> contents() {
                    return client.server().contents();
                }

                @Override
                public result<List<modelCircle>> circles() {
                    return client.server().circles();
                }

                @Override
                public result<List<modelNew>> news(enumRefModuleVersion module) {
                    return client.server().news(module);
                }

                @Override
                public result<List<modelReportedUser>> reported() {
                    return client.reports().all();
                }

                @Override
                public result<Double> points(String idUser) {
                    return client.users().points(idUser);
                }

                @Override
                public result<List<modelGroup>> mostFollowed(int count) {
                    return client.groups().mostFollowed(count);
                }

                @Override
                public result<followedGroups> followedBy(String idUser) {
                    return client.groups().followedBy(idUser);
                }
            };
        }
    }

    private final Host host;
    private final AccountState account;
    private final Journal journal;

    public StartupRun(Host host, AccountState account, Journal journal) {
        this.host = host;
        this.account = account;
        this.journal = journal;
    }

    public static boolean sessionLost(@Nullable String reason) {
        // an account excluded from this HiF has no session there either (HiF UNDERGROUND.md §6.1)
        return serverResponse.REASON_SESSION.equals(reason) || serverResponse.REASON_EXCLUDED.equals(reason);
    }

    @Override
    public StartupResult run(clientT7 client) {
        return run(Reader.of(client), client);
    }

    /** One run: what failed, and whether a failure came from a session the Temple no longer knows. */
    private static final class Steps {
        final Map<StartupStep, Failure> failures = new LinkedHashMap<>();
        boolean sessionLost;
    }

    StartupResult run(Reader reader, clientT7 client) {
        final Steps steps = new Steps();
        try {
            return sequence(reader, client, steps);
        } catch (RuntimeException e) {
            // an exception in the sequence (an unexpected value, an unreadable preference) left the loading screen
            // waiting forever: it shows as a failed step, with its detail
            Journals.error(journal, TAG, "séquence de démarrage : " + e, e);
            steps.failures.put(StartupStep.SEQUENCE, new Failure(null,
                    e.getClass().getSimpleName() + (e.getMessage() != null ? " : " + e.getMessage() : "")));
            return failed(steps);
        }
    }

    private StartupResult sequence(Reader reader, clientT7 client, Steps steps) {
        host.progress(StartupProgress.VERSIONS);
        final @Nullable modelVersionModule versions = value(steps, StartupStep.VERSIONS, reader.versions());
        if (versions == null) return failed(steps);
        host.serverVersions(versions);
        // a client too old loads nothing else: the Temple would refuse its calls (426 obsolete to every call of a
        // client older than its minimum, APRES-TESTS.md §13; the versions stay open)
        if (host.clientVersion() < versions.getVersionT8()) {
            Journals.info(journal, TAG, "version " + host.clientVersion() + " refusée, minimum "
                    + versions.getVersionT8() + " : écran de mise à jour");
            return new StartupResult(Kind.OBSOLETE, Collections.emptyMap(), false);
        }
        // the contents the Temple switched off for everyone (HiF beta-32) and the state of its ephemeral groups
        // (HiF beta-106): unknown keeps the last known
        final result<com.projectt48.T7.records.instanceContents> offered = reader.contents();
        if (offered.successful() && offered.value() != null) {
            host.disabledContents(offered.value().disabled());
            host.meshState(offered.value().meshState());
            Journals.info(journal, TAG, "groupes éphémères du serveur : " + offered.value().meshState());
            // the conversations between two accounts (HiF beta-110, CONVERSATIONS.md)
            host.conversationState(offered.value().conversationState());
            Journals.info(journal, TAG, "conversations à deux du serveur : " + offered.value().conversationState());
            // the longest voice note, set by the master HiF (FORMATS.md step 3)
            host.voiceNoteSeconds(offered.value().voiceNoteSeconds());
            Journals.info(journal, TAG, "note vocale la plus longue : " + offered.value().voiceNoteSeconds() + " s");
            host.mediaFormatSeconds(offered.value().shortLoopSeconds(), offered.value().slideSeconds());
            host.contentLimits(offered.value().limits());
            Journals.info(journal, TAG, "limites des événements et des enquêtes : " + offered.value().limits());
            Journals.info(journal, TAG, "boucle courte la plus longue : " + offered.value().shortLoopSeconds()
                    + " s, photo de diaporama : " + offered.value().slideSeconds() + " s");
        }

        host.progress(StartupProgress.CIRCLES);
        if (!loadCircles(reader, versions, steps) || !loadNews(reader, versions, steps)) return failed(steps);

        // without an account, its session and its profile, nothing that follows makes sense: back to the login
        final @Nullable String idUser = host.account();
        if (idUser == null || idUser.isEmpty() || !host.resume(idUser)) {
            Journals.info(journal, TAG, "pas de session à reprendre : écran de connexion");
            return new StartupResult(Kind.LOGIN, Collections.emptyMap(), false);
        }

        final @Nullable List<modelReportedUser> reported = value(steps, StartupStep.REPORTED, reader.reported());
        if (reported == null) return failed(steps);
        host.reported(new ArrayList<>(reported));

        host.progress(StartupProgress.GROUPS);
        if (!loadGroups(reader, client, idUser, steps)) return failed(steps);

        host.progress(StartupProgress.MEMBERS);
        return new StartupResult(Kind.READY, Collections.emptyMap(), false);
    }

    /** The circles, and the version that says when to read them again. */
    private boolean loadCircles(Reader reader, modelVersionModule versions, Steps steps) {
        if (host.circlesVersion() >= versions.getVersionCircle()) return true;
        final @Nullable List<modelCircle> circles = value(steps, StartupStep.CIRCLES, reader.circles());
        if (circles == null) return false;
        account.circles(new ArrayList<>(circles));
        host.circlesVersion(versions.getVersionCircle());
        return true;
    }

    /** The news, under the same condition of version. */
    private boolean loadNews(Reader reader, modelVersionModule versions, Steps steps) {
        if (host.newsVersion() >= versions.getVersionNews()) return true;
        final @Nullable List<modelNew> news = value(steps, StartupStep.NEWS, reader.news(host.module()));
        if (news == null) return false;
        host.news(new ArrayList<>(news), versions.getVersionNews());
        return true;
    }

    /** The points and the rights, the open groups sorted by type, then the groups followed. */
    private boolean loadGroups(Reader reader, clientT7 client, String idUser, Steps steps) {
        final @Nullable Double points = value(steps, StartupStep.POINTS, reader.points(idUser));
        if (points == null) return false;
        account.points(points);
        // the points were just read: only the rights are left
        account.refreshRights(client, idUser);

        final @Nullable List<modelGroup> groups = value(steps, StartupStep.GROUPS, reader.mostFollowed(MOST_FOLLOWED));
        if (groups == null) return false;
        final List<modelGroup> all = new ArrayList<>();
        final List<modelGroup> publics = new ArrayList<>();
        final List<modelGroup> protecteds = new ArrayList<>();
        final List<modelGroup> privates = new ArrayList<>();
        for (modelGroup group : groups) {
            final @Nullable enumTypeGroup type = group.getTypeGroup();
            if (type == enumTypeGroup.Private) {
                privates.add(group);
            } else {
                all.add(group);
                if (type == enumTypeGroup.Protected) protecteds.add(group);
                else publics.add(group);
            }
        }

        final @Nullable followedGroups followed = value(steps, StartupStep.FOLLOWED, reader.followedBy(idUser));
        if (followed == null) return false;
        all.addAll(followed.groups());
        host.groups(new StartupGroups(all, publics, protecteds, privates, new ArrayList<>(followed.requests())));
        return true;
    }

    /** Unwraps a result, noting why under the step's key when it failed. */
    private <T> @Nullable T value(Steps steps, StartupStep step, result<T> outcome) {
        if (outcome.successful() && outcome.value() != null) return outcome.value();
        // the session is no longer known: the step failed, but the login is what to offer, not the error window
        if (sessionLost(outcome.reason())) steps.sessionLost = true;
        Journals.warn(journal, TAG, "démarrage, étape " + step.key() + " : " + outcome.reason(), null);
        steps.failures.put(step, new Failure(outcome.reason(), null));
        return null;
    }

    private StartupResult failed(Steps steps) {
        final Map<StartupStep, Failure> failures = Collections.unmodifiableMap(new LinkedHashMap<>(steps.failures));
        return new StartupResult(steps.sessionLost ? Kind.LOGIN : Kind.FAILED, failures, steps.sessionLost);
    }
}
