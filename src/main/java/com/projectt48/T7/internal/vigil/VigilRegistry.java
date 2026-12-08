package com.projectt48.T7.internal.vigil;

import com.projectt48.T7.api.clientT7;
import com.projectt48.T7.host.Journal;
import com.projectt48.T6.model.mesh.modelMeshCharter;
import com.projectt48.T6.model.mesh.modelMeshMessage;
import com.projectt48.T7.interfaces.meshListener;
import com.projectt48.T7.interfaces.meshStore;
import com.projectt48.T7.interfaces.rtcEngine;
import com.projectt48.T7.internal.host.Journals;
import com.projectt48.T7.part.meshNetwork;
import com.projectt48.T7.vigil.Vigil;
import com.projectt48.T7.vigil.VigilFiles;
import com.projectt48.T7.vigil.VigilPlace;
import com.projectt48.T7.vigil.Vigils;
import org.jspecify.annotations.Nullable;

import java.util.concurrent.Executor;
import java.util.function.Consumer;

/**
 * The {@link Vigils}: T8 {@code MeshHost}'s static part before phase 9 of HiF T8-VERS-T7.md, without Android (the
 * preferences are the host's {@link Keeper}, the display thread its {@code main} executor).
 */
public final class VigilRegistry implements Vigils, VigilRun.Events {

    /** The tag of T8's {@code MeshHost}: the Logcat tags do not change. */
    static final String TAG = "MeshHost";

    /** How a network starts on a client and stops: T7's route {@code mesh}, a fake in the tests. */
    interface Starter {
        @Nullable meshNetwork start(clientT7 client, String idUser, @Nullable String installation, meshStore files,
                                    rtcEngine engine, meshListener listener, Journal journal);

        void stop(clientT7 client);
    }

    private static final Starter MESH = new Starter() {
        @Override
        public meshNetwork start(clientT7 client, String idUser, @Nullable String installation, meshStore files,
                                 rtcEngine engine, meshListener listener, Journal journal) {
            return client.mesh().start(idUser, installation, files, engine, listener, journal);
        }

        @Override
        public void stop(clientT7 client) {
            client.mesh().stop();
        }
    };

    private final Host host;
    private final Keeper keeper;
    private final Executor worker;
    private final Executor main;
    private final Runnable changed;
    private final Journal journal;
    private final Starter starter;
    private volatile @Nullable VigilRun shared;

    public VigilRegistry(Host host, Keeper keeper, Executor worker, Executor main, Runnable changed, Journal journal) {
        this(host, keeper, worker, main, changed, journal, MESH);
    }

    VigilRegistry(Host host, Keeper keeper, Executor worker, Executor main, Runnable changed, Journal journal,
                  Starter starter) {
        this.host = host;
        this.keeper = keeper;
        this.worker = worker;
        this.main = main;
        this.changed = changed;
        this.journal = journal;
        this.starter = starter;
    }

    // ------------------------------------------------------------------ life

    @Override
    public void start(@Nullable String idUser) {
        if (idUser == null || idUser.isEmpty()) return;
        worker.execute(() -> {
            final String chosen = keeper.server();
            if (!chosen.isEmpty()) {
                if (live(chosen)) return;
                keeper.server("");
                keeper.held(false);
            }
            launch("", host.main(), idUser);
            shown();
        });
    }

    @Override
    public void startFavourite(String server, clientT7 client, @Nullable String idUser) {
        if (idUser == null || idUser.isEmpty()) return;
        worker.execute(() -> {
            if (!VigilRules.sameServer(keeper.server(), server)) return;
            launch(server, client, idUser);
            shown();
        });
    }

    /** Starts on {@code server} with its client, closing the network of another server or account first. */
    private synchronized void launch(String server, clientT7 client, String idUser) {
        final @Nullable VigilRun current = shared;
        if (current != null && current.me().equals(idUser) && VigilRules.sameServer(current.server, server)) return;
        if (current != null) current.close();
        shared = null;
        // one archive for the network and the screens: two would each keep their own copy
        final VigilFiles files = host.files(idUser);
        final VigilRun run = new VigilRun(server, client, idUser, files, this, () -> starter.stop(client), journal);
        try {
            final @Nullable meshNetwork network = starter.start(client, idUser, host.installation(), files,
                    host.engine(), run, journal);
            run.network(network);
            if (network != null) {
                network.allowDirect(keeper.direct());
                network.relayFallback(keeper.relayFallback());
                network.acceptInvitations(keeper.invitable());
            }
            shared = run;
            remember(run);
        } catch (RuntimeException failed) {
            Journals.warn(journal, TAG, "start : " + failed, null);
        }
    }

    @Override
    public void moveTo(String target, Consumer<VigilPlace> answer) {
        worker.execute(() -> {
            final VigilPlace place;
            synchronized (this) {
                place = VigilRules.place(where(), held(), target);
                if (place == VigilPlace.MOVED) {
                    keeper.server(target);
                    keeper.held(false);
                    final @Nullable VigilRun current = shared;
                    shared = null;
                    if (current != null) current.close();
                    startHere(target);
                } else if (place == VigilPlace.HERE && shared == null) {
                    startHere(target);
                }
            }
            shown();
            main.execute(() -> answer.accept(place));
        });
    }

    @Override
    public void release(String server, Consumer<Boolean> answer) {
        worker.execute(() -> {
            boolean free = true;
            synchronized (this) {
                if (!VigilRules.sameServer(where(), server) || where().isEmpty()) {
                    free = true;
                } else if (held()) {
                    free = false;
                } else {
                    keeper.server("");
                    keeper.held(false);
                    final @Nullable VigilRun current = shared;
                    shared = null;
                    if (current != null) current.close();
                    startHere("");
                }
            }
            shown();
            final boolean released = free;
            main.execute(() -> answer.accept(released));
        });
    }

    /** Starts on the main server, or on a favourite whose session is opened if needed (a quick call). */
    private void startHere(String server) {
        if (server.isEmpty()) {
            final @Nullable String idUser = host.account();
            if (idUser != null && !idUser.isEmpty()) launch("", host.main(), idUser);
            return;
        }
        final @Nullable Opened opened = host.opened(server);
        if (opened != null) launch(server, opened.client(), opened.idUser());
    }

    @Override
    public String chosen() {
        return keeper.server();
    }

    @Override
    public boolean holds(String server) {
        return VigilRules.sameServer(where(), server) && held();
    }

    /** Where the network runs now, else where it was kept. */
    private String where() {
        final @Nullable VigilRun current = shared;
        return current != null ? current.server : keeper.server();
    }

    /** Does the account hold its Vigil (created or joined) where it lives? Read from the network when it runs. */
    private boolean held() {
        final @Nullable VigilRun current = shared;
        if (current != null) return !current.groups().isEmpty();
        return keeper.held();
    }

    /** Is {@code server} still a favourite with its stream? */
    private boolean live(String server) {
        for (String favourite : host.live()) if (VigilRules.sameServer(favourite, server)) return true;
        return false;
    }

    /** Keeps whether a Vigil is held, for the time this server's stream is not open yet. */
    private void remember(VigilRun run) {
        if (shared != run) return;
        keeper.held(!run.groups().isEmpty());
    }

    @Override
    public void heard(VigilRun run, modelMeshMessage message) {
        // only the network that runs now: one closed a moment ago is not the account's any more
        if (shared != run) return;
        try {
            host.heard(run.server, message);
        } catch (RuntimeException failed) {
            Journals.warn(journal, TAG, "heard : " + failed, null);
        }
    }

    @Override
    public void invited(VigilRun run, modelMeshCharter charter) {
        if (shared != run) return;
        try {
            host.invited(run.server, charter);
        } catch (RuntimeException failed) {
            Journals.warn(journal, TAG, "invited : " + failed, null);
        }
    }

    @Override
    public void changed(VigilRun run) {
        remember(run);
        shown();
    }

    @Override
    public void shown() {
        main.execute(changed);
    }

    @Override
    public void stop() {
        worker.execute(() -> {
            synchronized (this) {
                final @Nullable VigilRun current = shared;
                shared = null;
                if (current != null) current.close();
                try {
                    starter.stop(host.main());
                } catch (RuntimeException failed) {
                    Journals.warn(journal, TAG, "stop : " + failed, null);
                }
                // the next account starts on its main server
                keeper.server("");
                keeper.held(false);
                host.eraseFiles();
            }
            shown();
        });
    }

    @Override
    public @Nullable Vigil current() {
        return shared;
    }

    @Override
    public void background(Runnable task) {
        worker.execute(task);
    }

    // ------------------------------------------------------------------ the setting « direct »

    @Override
    public boolean allowDirect() {
        return keeper.direct();
    }

    @Override
    public void allowDirect(boolean allow) {
        keeper.direct(allow);
        final @Nullable VigilRun current = shared;
        final @Nullable meshNetwork running = current == null ? null : current.network();
        if (running != null) running.allowDirect(allow);
    }

    // ------------------------------------------------------------------ the relay when the direct fails

    @Override
    public boolean relayFallback() {
        return keeper.relayFallback();
    }

    @Override
    public void relayFallback(boolean fallback) {
        keeper.relayFallback(fallback);
        final @Nullable VigilRun current = shared;
        final @Nullable meshNetwork running = current == null ? null : current.network();
        if (running != null) running.relayFallback(fallback);
    }

    // ------------------------------------------------------------------ the setting « Qui peut m'inviter »

    @Override
    public boolean acceptInvitations() {
        return keeper.invitable();
    }

    @Override
    public void acceptInvitations(boolean accept) {
        keeper.invitable(accept);
        final @Nullable VigilRun current = shared;
        final @Nullable meshNetwork running = current == null ? null : current.network();
        if (running != null) running.acceptInvitations(accept);
    }
}
