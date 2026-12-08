package com.projectt48.T7.vigil;

import com.projectt48.T6.model.mesh.modelMeshCharter;
import com.projectt48.T6.model.mesh.modelMeshMessage;
import com.projectt48.T7.api.clientT7;
import com.projectt48.T7.host.Journal;
import com.projectt48.T7.interfaces.rtcEngine;
import com.projectt48.T7.internal.vigil.VigilRegistry;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

/**
 * The Vigils of the account signed in (HiF SANS-SERVEUR.md; T8 {@code MeshHost} before phase 9 of HiF T8-VERS-T7.md):
 * started when a stream gives its keys, stopped at sign out.
 *
 * <p>One ephemeral Vigil for the whole account, whatever server launches it (owner, 2026-11-22): it lives on the main
 * server or on one favourite, whose stream carries its signals ({@link #moveTo}). The server chosen is kept, so that
 * the stream of that server starts it again after a restart; a favourite that lost its stream gives the Vigil back to
 * the main server.
 *
 * <p>Everything runs on the worker the host gives, one task at a time; the calls that reach HiF (create, invite…)
 * go through {@link #background}. {@code changed} and the answers come on the host's main executor.
 */
public interface Vigils {

    /** What only the host has. */
    interface Host {

        /** The client of the main server. */
        clientT7 main();

        /** A favourite whose session is opened (a quick call), or {@code null}. */
        @Nullable Opened opened(String server);

        /** The favourites whose stream is open. */
        List<String> live();

        /** The account signed in; {@code null} or empty when none. */
        @Nullable String account();

        /** This installation, written in the device certificate. */
        @Nullable String installation();

        /** The WebRTC engine of this device. */
        rtcEngine engine();

        /** The files of the Vigils of {@code idUser}. */
        VigilFiles files(String idUser);

        /** Erases the files of the Vigils of every account of this device. */
        void eraseFiles();

        /**
         * A text of another member of the Vigil, checked, on {@code server} ({@code ""} for the main server), on T7's
         * thread: the host may tell it outside of its screens (owner, 2026-12-06: the channel « Messages » covers the
         * ephemeral group, and nothing posted there). Texts caught up from the other members come here too: their
         * {@code iat} says when they were written.
         */
        default void heard(String server, modelMeshMessage message) {
        }

        /**
         * An invitation to a Vigil on {@code server}, on T7's thread (owner, 2026-12-07: « rien ne permet de savoir que
         * l'on était invité »): the host may tell it outside of its screens. An invitation shown again after a restart
         * (a member's knock) comes here again.
         */
        default void invited(String server, modelMeshCharter charter) {
        }
    }

    /** A favourite's session: its client and the account there. */
    record Opened(clientT7 client, String idUser) {
    }

    /** Where the host keeps the choices of this device (its settings, until the next format of the Store). */
    interface Keeper {

        /** The server the Vigil lives on: {@code ""} for the main server. */
        String server();

        void server(String server);

        /** The account held a Vigil there when last seen (the stream of that server may not be open yet). */
        boolean held();

        void held(boolean held);

        /** Links may go direct (this device's address shown to the member), when the member allows it too. */
        boolean direct();

        void direct(boolean direct);

        /** With the direct allowed, the relay when the direct cannot be made (owner, 2026-12-08); off by default. */
        boolean relayFallback();

        void relayFallback(boolean fallback);

        /** « Qui peut m'inviter » (owner, 2026-12-08): {@code true} for everyone, {@code false} for no one. */
        boolean invitable();

        void invitable(boolean invitable);
    }

    /**
     * @param worker  one task at a time: the calls that reach HiF block
     * @param main    where {@code changed} and the answers run (the display thread)
     * @param changed what the screens do when something changed: read again
     */
    static Vigils create(Host host, Keeper keeper, Executor worker, Executor main, Runnable changed, Journal journal) {
        return new VigilRegistry(host, keeper, worker, main, changed, journal);
    }

    /** Starts the Vigils on the main server, once; never blocks. A Vigil living on a favourite waits for its stream. */
    void start(@Nullable String idUser);

    /** The same from a favourite's stream: starts only when the Vigil lives on that favourite. */
    void startFavourite(String server, clientT7 client, @Nullable String idUser);

    /** The account asks for its ephemeral Vigil on {@code target} ({@code ""} for the main server). */
    void moveTo(String target, Consumer<VigilPlace> answer);

    /**
     * Before a server leaves the favourites or the list: {@code false} when the account holds its Vigil there (it is
     * left or deleted first); a Vigil not held there goes back to the main server.
     */
    void release(String server, Consumer<Boolean> answer);

    /** The server the Vigil lives on, as kept: {@code ""} for the main server. */
    String chosen();

    /** Does the account hold its ephemeral Vigil on {@code server} ({@code ""} for the main server)? */
    boolean holds(String server);

    /** Stops the Vigils (sign out): the links close and every Vigil of the device is erased (owner, 2026-11-15). */
    void stop();

    /** The Vigils running, or {@code null} before a stream opened. */
    @Nullable Vigil current();

    /** Runs a call that reaches HiF on the worker. */
    void background(Runnable task);

    boolean allowDirect();

    void allowDirect(boolean allow);

    /**
     * With the direct allowed: {@code true} takes the relay of HiF when the direct cannot be made with a member,
     * {@code false} never (owner, 2026-12-08: « jamais de relais » unless this box is ticked).
     */
    boolean relayFallback();

    void relayFallback(boolean fallback);

    /** « Qui peut m'inviter » (owner, 2026-12-08): {@code true} for everyone, {@code false} for no one. */
    boolean acceptInvitations();

    /** Kept on the device; {@code false} declines every new invitation as it arrives, without showing it. */
    void acceptInvitations(boolean accept);
}
