package com.projectt48.T7.internal.startup;

import com.projectt48.T6.enums.enumGroupContent;
import com.projectt48.T6.enums.enumRefActionGroupSuivi;
import com.projectt48.T6.enums.enumRefModuleVersion;
import com.projectt48.T6.enums.enumTypeGroup;
import com.projectt48.T6.model.modelCircle;
import com.projectt48.T6.model.modelCircleRights;
import com.projectt48.T6.model.modelGroup;
import com.projectt48.T6.model.modelNew;
import com.projectt48.T6.model.modelReportedUser;
import com.projectt48.T6.model.modelRequestGroup;
import com.projectt48.T6.model.modelVersionModule;
import com.projectt48.T7.account.AccountState;
import com.projectt48.T7.account.CircleRule;
import com.projectt48.T7.api.clientT7;
import com.projectt48.T7.chat.UserDirectory;
import com.projectt48.T7.records.followedGroups;
import com.projectt48.T7.records.result;
import com.projectt48.T7.records.serverResponse;
import com.projectt48.T7.startup.Startup;
import com.projectt48.T7.startup.StartupGroups;
import com.projectt48.T7.startup.StartupProgress;
import com.projectt48.T7.startup.StartupResult;
import com.projectt48.T7.startup.StartupResult.Kind;
import com.projectt48.T7.startup.StartupStep;
import com.projectt48.T7.testkit.RecordingJournal;
import org.jspecify.annotations.Nullable;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * The startup sequence (HiF T8-VERS-T7.md, phase 7): versions first, a client too old loads nothing else, the circles
 * and the news only when their version changed, the login without a session, the error window step by step, the login
 * again when the Temple no longer knows the session (T8's fonctionFirstActivityCallNetwork before phase 7).
 */
public class StartupRunTest {

    private final RecordingJournal journal = new RecordingJournal();
    private final Host host = new Host();
    private final Account account = new Account();
    private final Hif hif = new Hif();
    private final StartupRun startup = new StartupRun(host, account, journal);

    /** The host as the scenario sets it, recording what it is given. */
    static final class Host implements Startup.Host {
        final List<String> calls = new ArrayList<>();
        int clientVersion = 200;
        int circlesVersion;
        int newsVersion;
        @Nullable String account = "ada";
        boolean resume = true;
        @Nullable StartupGroups groups;

        @Override
        public enumRefModuleVersion module() {
            return enumRefModuleVersion.T8android;
        }

        @Override
        public void progress(StartupProgress progress) {
            calls.add("progress " + progress);
        }

        @Override
        public void serverVersions(modelVersionModule versions) {
            calls.add("serverVersions");
        }

        @Override
        public int clientVersion() {
            return clientVersion;
        }

        @Override
        public int circlesVersion() {
            return circlesVersion;
        }

        @Override
        public int newsVersion() {
            return newsVersion;
        }

        @Override
        public void disabledContents(Set<enumGroupContent> off) {
            calls.add("disabled " + off.size());
        }

        @Override
        public void meshState(String state) {
            calls.add("mesh " + state);
        }

        @Override
        public void circlesVersion(int version) {
            calls.add("circles v" + version);
        }

        @Override
        public void news(List<modelNew> news, int version) {
            calls.add("news " + news.size() + " v" + version);
        }

        @Override
        public @Nullable String account() {
            return account;
        }

        @Override
        public boolean resume(String idUser) {
            calls.add("resume " + idUser);
            return resume;
        }

        @Override
        public void reported(List<modelReportedUser> reported) {
            calls.add("reported " + reported.size());
        }

        @Override
        public void groups(StartupGroups groups) {
            calls.add("groups");
            this.groups = groups;
        }
    }

    /** Records what the startup keeps in the account (phase 8) and the reading of the rights that follows the points. */
    static final class Account implements AccountState {
        final List<String> calls = new ArrayList<>();

        @Override
        public boolean refresh(clientT7 client, @Nullable String idUser) {
            throw new AssertionError("the startup reads the points itself");
        }

        @Override
        public boolean refreshRights(clientT7 client, @Nullable String idUser) {
            calls.add("rights " + idUser);
            return true;
        }

        @Override
        public boolean refreshPoints(clientT7 client, @Nullable String idUser) {
            throw new AssertionError("the startup reads the points itself");
        }

        @Override
        public CircleRule rule(UserDirectory users, @Nullable String idUser) {
            throw new AssertionError();
        }

        @Override
        public CircleRule ruleIn(UserDirectory users, @Nullable String idUser, @Nullable modelGroup group) {
            throw new AssertionError();
        }

        @Override
        public long timeDisplayOf(UserDirectory users, @Nullable String idUser) {
            throw new AssertionError();
        }

        @Override
        public @Nullable modelCircleRights rights() {
            throw new AssertionError();
        }

        @Override
        public double points() {
            throw new AssertionError();
        }

        @Override
        public void points(double points) {
            calls.add("points " + points);
        }

        @Override
        public List<modelCircle> circles() {
            throw new AssertionError();
        }

        @Override
        public void circles(List<modelCircle> circles) {
            calls.add("circles " + circles.size());
        }
    }

    /** HiF as the scenario sets it. */
    static final class Hif implements StartupRun.Reader {
        result<modelVersionModule> versions = result.success(versionsOf(200, 3, 2));
        result<List<modelCircle>> circles = result.success(List.of(new modelCircle(), new modelCircle()));
        result<List<modelNew>> news = result.success(List.of(new modelNew()));
        result<List<modelReportedUser>> reported = result.success(List.of());
        result<Double> points = result.success(12.5);
        result<List<modelGroup>> most = result.success(List.of(group("p1", enumTypeGroup.Public),
                group("r1", enumTypeGroup.Protected), group("s1", enumTypeGroup.Private), group("n1", null)));
        result<followedGroups> followed = result.success(new followedGroups(List.of(group("f1", enumTypeGroup.Private)),
                List.of(new modelRequestGroup())));
        @Nullable RuntimeException failure;

        @Override
        public result<modelVersionModule> versions() {
            if (failure != null) throw failure;
            return versions;
        }

        @Override
        public result<com.projectt48.T7.records.instanceContents> contents() {
            return result.success(new com.projectt48.T7.records.instanceContents(Set.of(enumGroupContent.location),
                    "port"));
        }

        @Override
        public result<List<modelCircle>> circles() {
            return circles;
        }

        @Override
        public result<List<modelNew>> news(enumRefModuleVersion module) {
            return news;
        }

        @Override
        public result<List<modelReportedUser>> reported() {
            return reported;
        }

        @Override
        public result<Double> points(String idUser) {
            return points;
        }

        @Override
        public result<List<modelGroup>> mostFollowed(int count) {
            return most;
        }

        @Override
        public result<followedGroups> followedBy(String idUser) {
            return followed;
        }
    }

    private static modelVersionModule versionsOf(int client, int circles, int news) {
        final modelVersionModule versions = new modelVersionModule();
        versions.setVersionT8(client);
        versions.setVersionCircle(circles);
        versions.setVersionNews(news);
        return versions;
    }

    private static modelGroup group(String id, @Nullable enumTypeGroup type) {
        final modelGroup group = new modelGroup();
        group.setIdGroup(id);
        group.setTypeGroup(type);
        return group;
    }

    private static List<String> ids(List<modelGroup> groups) {
        return groups.stream().map(modelGroup::getIdGroup).toList();
    }

    private StartupResult run() {
        return startup.run(hif, null);
    }

    @Test
    public void everythingIsReadInOrderAndSortedAsTheTabsShowIt() {
        final StartupResult result = run();
        assertEquals(Kind.READY, result.kind());
        assertTrue(result.failures().isEmpty());
        assertEquals(List.of("progress VERSIONS", "serverVersions", "disabled 1", "mesh port", "progress CIRCLES", "circles v3",
                "news 1 v2", "resume ada", "reported 0", "progress GROUPS", "groups", "progress MEMBERS"), host.calls);
        assertEquals("T7 keeps the circles and the points; the points were read: only the rights are left",
                List.of("circles 2", "points 12.5", "rights ada"), account.calls);
        assertEquals(List.of("p1", "r1", "n1", "f1"), ids(host.groups.all()));
        assertEquals(List.of("p1", "n1"), ids(host.groups.publics()));
        assertEquals(List.of("r1"), ids(host.groups.protecteds()));
        assertEquals(List.of("s1"), ids(host.groups.privates()));
        assertEquals(1, host.groups.requests().size());
    }

    @Test
    public void aClientTooOldLoadsNothingElse() {
        host.clientVersion = 199;
        final StartupResult result = run();
        assertEquals(Kind.OBSOLETE, result.kind());
        assertEquals(List.of("progress VERSIONS", "serverVersions"), host.calls);
    }

    @Test
    public void theCirclesAndTheNewsAreReadOnlyWhenTheirVersionChanged() {
        host.circlesVersion = 3;
        host.newsVersion = 5;
        assertEquals(Kind.READY, run().kind());
        assertFalse(host.calls.stream().anyMatch(call -> call.startsWith("circles") || call.startsWith("news")));
        assertFalse(account.calls.stream().anyMatch(call -> call.startsWith("circles")));
    }

    @Test
    public void withoutAnAccountOrASessionTheLoginComes() {
        host.account = "";
        StartupResult result = run();
        assertEquals(Kind.LOGIN, result.kind());
        assertFalse(result.sessionLost());

        host.account = "ada";
        host.resume = false;
        result = run();
        assertEquals(Kind.LOGIN, result.kind());
        assertFalse("nothing to say: no session to resume", result.sessionLost());
        assertFalse(host.calls.contains("reported 0"));
    }

    @Test
    public void aFailedStepOpensTheErrorWindowWithItsReason() {
        hif.most = result.failure("unreachable");
        final StartupResult outcome = run();
        assertEquals(Kind.FAILED, outcome.kind());
        assertEquals(Set.of(StartupStep.GROUPS), outcome.failures().keySet());
        assertEquals("unreachable", outcome.failures().get(StartupStep.GROUPS).reason());
        assertNull(outcome.failures().get(StartupStep.GROUPS).detail());
        assertEquals(1, journal.find(com.projectt48.T7.host.Journal.Level.WARN, "étape groups : unreachable").size());

        hif.most = result.success(List.of());
        hif.circles = result.failure("offline");
        assertEquals("the news are not read after the circles failed", Set.of(StartupStep.CIRCLES),
                run().failures().keySet());
    }

    @Test
    public void aSessionTheTempleNoLongerKnowsLeadsToTheLogin() {
        hif.reported = result.failure(serverResponse.REASON_SESSION);
        final StartupResult result = run();
        assertEquals(Kind.LOGIN, result.kind());
        assertTrue("the login screen says why", result.sessionLost());
        assertTrue(Startup.sessionLost(serverResponse.REASON_SESSION));
        assertFalse(Startup.sessionLost("unreachable"));
        assertFalse(Startup.sessionLost(null));
    }

    @Test
    public void anExceptionOfTheSequenceIsAFailedStepWithItsDetail() {
        hif.failure = new IllegalStateException("unreadable");
        final StartupResult result = run();
        assertEquals(Kind.FAILED, result.kind());
        assertNull(result.failures().get(StartupStep.SEQUENCE).reason());
        assertEquals("IllegalStateException : unreadable", result.failures().get(StartupStep.SEQUENCE).detail());
        assertEquals(1, journal.find(com.projectt48.T7.host.Journal.Level.ERROR, "séquence de démarrage").size());
    }

    @Test
    public void theStepsKeepTheirKeys() {
        assertEquals(List.of("versions", "circles", "news", "reported", "points", "groups", "followed", "sequence"),
                java.util.Arrays.stream(StartupStep.values()).map(StartupStep::key).toList());
    }
}
