package com.projectt48.T7.internal.vigil;

import com.projectt48.T6.model.mesh.modelMeshMessage;
import com.projectt48.T7.api.clientT7;
import com.projectt48.T7.host.Journal;
import com.projectt48.T7.interfaces.meshListener;
import com.projectt48.T7.interfaces.meshStore;
import com.projectt48.T7.interfaces.rtcEngine;
import com.projectt48.T7.part.meshNetwork;
import com.projectt48.T7.testkit.FakeClock;
import com.projectt48.T7.testkit.RecordingJournal;
import com.projectt48.T7.vigil.VigilFiles;
import com.projectt48.T7.vigil.VigilPlace;
import com.projectt48.T7.vigil.Vigils;
import org.jspecify.annotations.Nullable;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * The Vigils of the account (T8's MeshHost before phase 9 of HiF T8-VERS-T7.md): one ephemeral Vigil for the whole
 * account, on the main server or on one favourite whose stream carries it; the choice kept; the logout erases them.
 */
public class VigilRegistryTest {

    private static final String B = "https://b.exemple.org";

    @Rule
    public final TemporaryFolder folder = new TemporaryFolder();

    private final RecordingJournal journal = new RecordingJournal();
    private final List<String> calls = new ArrayList<>();
    private final Host host = new Host();
    private final Keeper keeper = new Keeper();
    private int changed;
    private @Nullable RuntimeException startFails;
    private final VigilRegistry vigils = new VigilRegistry(host, keeper, Runnable::run, Runnable::run,
            () -> changed++, journal, new VigilRegistry.Starter() {
        @Override
        public @Nullable meshNetwork start(clientT7 client, String idUser, @Nullable String installation,
                                           meshStore files, rtcEngine engine, meshListener listener,
                                           Journal journal) {
            calls.add("start " + idUser + " " + installation);
            if (startFails != null) throw startFails;
            return null;
        }

        @Override
        public void stop(clientT7 client) {
            calls.add("stop");
        }
    });

    /** The host as the scenario sets it. */
    final class Host implements Vigils.Host {
        final List<String> live = new ArrayList<>();
        Vigils.@Nullable Opened opened;
        @Nullable String account = "ada";
        int erased;

        @Override
        public clientT7 main() {
            return null;
        }

        @Override
        public Vigils.@Nullable Opened opened(String server) {
            return opened;
        }

        @Override
        public List<String> live() {
            return live;
        }

        @Override
        public @Nullable String account() {
            return account;
        }

        @Override
        public String installation() {
            return "phone";
        }

        @Override
        public rtcEngine engine() {
            return null;
        }

        @Override
        public VigilFiles files(String idUser) {
            return VigilFiles.create(folder.getRoot(), idUser, null, new FakeClock(0), Journal.SILENT);
        }

        @Override
        public void eraseFiles() {
            erased++;
        }

        final List<String> heard = new ArrayList<>();

        @Override
        public void heard(String server, modelMeshMessage message) {
            heard.add(server + "|" + message.author() + ":" + message.body());
        }
    }

    /** The settings of the device. */
    static final class Keeper implements Vigils.Keeper {
        String server = "";
        boolean held;
        boolean direct;
        boolean invitable = true;
        boolean fallback;

        @Override
        public String server() {
            return server;
        }

        @Override
        public void server(String server) {
            this.server = server;
        }

        @Override
        public boolean held() {
            return held;
        }

        @Override
        public void held(boolean held) {
            this.held = held;
        }

        @Override
        public boolean direct() {
            return direct;
        }

        @Override
        public void direct(boolean direct) {
            this.direct = direct;
        }

        @Override
        public boolean relayFallback() {
            return fallback;
        }

        @Override
        public void relayFallback(boolean fallback) {
            this.fallback = fallback;
        }

        @Override
        public boolean invitable() {
            return invitable;
        }

        @Override
        public void invitable(boolean invitable) {
            this.invitable = invitable;
        }
    }

    /** Owner, 2026-12-06: the texts of the other members reach the host, which may notify them. */
    @Test
    public void theTextsOfTheOtherMembersReachTheHost() {
        vigils.start("ada");
        final VigilRun run = (VigilRun) vigils.current();
        run.onMessage(new modelMeshMessage("g", "bob", 1, modelMeshMessage.TEXT, "salut", 10));
        // never the account's own texts, nor a change of name
        run.onMessage(new modelMeshMessage("g", "ada", 2, modelMeshMessage.TEXT, "moi", 11));
        run.onMessage(new modelMeshMessage("g", "bob", 3, modelMeshMessage.NAME, "Nom", 12));
        assertEquals(List.of("|bob:salut"), host.heard);
    }

    @Test
    public void theVigilsStartOnTheMainServerOnce() {
        vigils.start("ada");
        vigils.start("ada");
        assertEquals(List.of("start ada phone"), calls);
        assertEquals("", vigils.current().server());
        assertEquals("ada", vigils.current().me());
        assertTrue(changed > 0);
        vigils.start(null);
        vigils.start("");
        assertEquals(1, calls.size());
    }

    @Test
    public void aVigilLivingOnALiveFavouriteWaitsForItsStream() {
        keeper.server = B;
        host.live.add(B + "/");
        vigils.start("ada");
        assertTrue(calls.isEmpty());
        assertNull(vigils.current());

        vigils.startFavourite("https://other.org", null, "ada");
        assertTrue("not the favourite it lives on", calls.isEmpty());
        vigils.startFavourite(B, null, "ada@b");
        assertEquals(List.of("start ada@b phone"), calls);
        assertEquals(B, vigils.current().server());
    }

    @Test
    public void aFavouriteThatLostItsStreamGivesTheVigilBackToTheMainServer() {
        keeper.server = B;
        keeper.held = true;
        vigils.start("ada");
        assertEquals("", keeper.server);
        assertFalse(keeper.held);
        assertEquals(List.of("start ada phone"), calls);
    }

    @Test
    public void notHeldTheVigilMovesToTheServerAsked() {
        host.opened = new Vigils.Opened(null, "ada@b");
        final List<VigilPlace> answers = new ArrayList<>();
        vigils.moveTo(B, answers::add);
        assertEquals(List.of(VigilPlace.MOVED), answers);
        assertEquals(B, keeper.server);
        assertEquals(List.of("start ada@b phone"), calls);

        vigils.moveTo(B + "/", answers::add);
        assertEquals("it lives there now", VigilPlace.HERE, answers.get(1));
        assertEquals(1, calls.size());
    }

    @Test
    public void heldElsewhereTheVigilStaysWhereItIs() {
        keeper.held = true;
        final List<VigilPlace> answers = new ArrayList<>();
        vigils.moveTo(B, answers::add);
        assertEquals(List.of(VigilPlace.ELSEWHERE), answers);
        assertEquals("", keeper.server);
        assertTrue(calls.isEmpty());
        assertTrue(vigils.holds(""));
        assertFalse(vigils.holds(B));
    }

    @Test
    public void aServerLeavesOnlyWhenTheVigilIsNotHeldThere() {
        keeper.server = B;
        keeper.held = true;
        final List<Boolean> answers = new ArrayList<>();
        vigils.release(B, answers::add);
        assertEquals(List.of(false), answers);
        assertEquals(B, keeper.server);

        keeper.held = false;
        vigils.release(B, answers::add);
        assertEquals(true, answers.get(1));
        assertEquals("back to the main server", "", keeper.server);
        assertEquals(List.of("start ada phone"), calls);

        vigils.release("https://other.org", answers::add);
        assertEquals("not where it lives: free", true, answers.get(2));
    }

    @Test
    public void theLogoutStopsAndErasesEverything() {
        vigils.start("ada");
        keeper.server = B;
        vigils.stop();
        assertNull(vigils.current());
        assertEquals(List.of("start ada phone", "stop", "stop"), calls);
        assertEquals("the next account starts on its main server", "", keeper.server);
        assertEquals(1, host.erased);
    }

    @Test
    public void aFailedStartIsJournaledAndNothingRuns() {
        startFails = new IllegalStateException("no keys");
        vigils.start("ada");
        assertNull(vigils.current());
        assertEquals(1, journal.find(Journal.Level.WARN, "start : java.lang.IllegalStateException: no keys").size());
    }

    @Test
    public void theDirectSettingIsKept() {
        assertFalse(vigils.allowDirect());
        vigils.allowDirect(true);
        assertTrue(keeper.direct);
        assertTrue(vigils.allowDirect());
    }

    @Test
    public void theInvitationSettingIsKept() {
        assertTrue("everyone by default", vigils.acceptInvitations());
        vigils.acceptInvitations(false);
        assertFalse(keeper.invitable);
        assertFalse(vigils.acceptInvitations());
    }

    @Test
    public void theBackgroundRunsOnTheWorker() {
        final List<String> ran = new ArrayList<>();
        vigils.background(() -> ran.add("call"));
        assertEquals(List.of("call"), ran);
    }
}
