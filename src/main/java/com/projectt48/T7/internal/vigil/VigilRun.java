package com.projectt48.T7.internal.vigil;

import com.projectt48.T6.model.mesh.modelMeshCharter;
import com.projectt48.T6.model.mesh.modelMeshMessage;
import com.projectt48.T7.api.clientT7;
import com.projectt48.T7.host.Journal;
import com.projectt48.T7.interfaces.meshListener;
import com.projectt48.T7.internal.host.Journals;
import com.projectt48.T7.part.meshNetwork;
import com.projectt48.T7.vigil.Vigil;
import com.projectt48.T7.vigil.VigilFiles;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The Vigils of one account running on one server: T8 {@code MeshHost}'s instance before phase 9 of HiF
 * T8-VERS-T7.md. What T7's network reports comes here first, then goes to the {@link VigilRegistry}.
 */
final class VigilRun implements Vigil, meshListener {

    /** What the registry does when this run reports something. */
    interface Events {
        /** Something changed that may change whether a Vigil is held: kept, then the screens read again. */
        void changed(VigilRun run);

        /** Something to show only: the screens read again. */
        void shown();

        /** A text of another member: the host may tell it. */
        void heard(VigilRun run, modelMeshMessage message);

        /** An invitation to a Vigil: the host may tell it (2026-12-07). */
        default void invited(VigilRun run, modelMeshCharter charter) {
        }
    }

    /** The server whose stream carries the signals: {@code ""} for the main server. */
    final String server;
    /** The client of that server: its stream and its route {@code mesh}. */
    final clientT7 client;
    private final String me;
    private final VigilFiles files;
    private final Events events;
    /** Stops the network on {@link #client}. */
    private final Runnable stop;
    private final Journal journal;
    private volatile @Nullable meshNetwork network;
    private final Set<String> links = Collections.synchronizedSet(new HashSet<>());
    /** Why a link is not open, by group and member (2026-12-08): the member's sheet says it. */
    private final java.util.Map<String, String> troubles = new java.util.concurrent.ConcurrentHashMap<>();
    private volatile @Nullable String lastProblem;

    VigilRun(String server, clientT7 client, String me, VigilFiles files, Events events, Runnable stop,
             Journal journal) {
        this.server = server;
        this.client = client;
        this.me = me;
        this.files = files;
        this.events = events;
        this.stop = stop;
        this.journal = journal;
    }

    void network(@Nullable meshNetwork network) {
        this.network = network;
    }

    /** Closes the links on the client it was started on: T7 drops its network, a later start builds a new one. */
    void close() {
        try {
            stop.run();
        } catch (RuntimeException failed) {
            Journals.warn(journal, VigilRegistry.TAG, "close : " + failed, null);
        }
        links.clear();
    }

    // ------------------------------------------------------------------ what the screens read

    @Override
    public String me() {
        return me;
    }

    @Override
    public String server() {
        return server;
    }

    @Override
    public @Nullable meshNetwork network() {
        return network;
    }

    @Override
    public List<modelMeshCharter> groups() {
        final @Nullable meshNetwork running = network;
        return running == null ? new ArrayList<>() : running.groups();
    }

    @Override
    public List<modelMeshCharter> invitations() {
        final @Nullable meshNetwork running = network;
        return running == null ? new ArrayList<>() : running.invitations();
    }

    @Override
    public @Nullable modelMeshCharter group(String id) {
        for (modelMeshCharter charter : groups()) if (charter.group().equals(id)) return charter;
        return null;
    }

    @Override
    public List<modelMeshMessage> texts(String group) {
        return VigilEdits.current(files.timeline(group));
    }

    @Override
    public byte @Nullable [] media(String group, String author, long seq) {
        return files.media(group, author, seq);
    }

    @Override
    public List<modelMeshMessage> history(String group, String author, long seq) {
        return VigilEdits.history(files.timeline(group), author, seq);
    }

    @Override
    public @Nullable String name(String group) {
        @Nullable String name = null;
        for (modelMeshMessage message : files.timeline(group)) {
            if (modelMeshMessage.NAME.equals(message.kind())) name = message.body();
        }
        return name;
    }

    @Override
    public boolean linked(String group, String member) {
        return links.contains(group + "\n" + member);
    }

    @Override
    public @Nullable String route(String group, String member) {
        final @Nullable meshNetwork running = network;
        return running == null ? null : running.route(group, member);
    }

    @Override
    public @Nullable String trouble(String group, String member) {
        return troubles.get(group + "\n" + member);
    }

    @Override
    public List<String> pending(String group) {
        final @Nullable meshNetwork running = network;
        return running == null ? new ArrayList<>() : running.pending(group);
    }

    @Override
    public long pendingSince(String group, String account) {
        final @Nullable meshNetwork running = network;
        return running == null ? 0 : running.pendingSince(group, account);
    }

    @Override
    public long invitationExpiresAt(String group) {
        final @Nullable meshNetwork running = network;
        return running == null ? 0 : running.invitationExpiresAt(group);
    }

    @Override
    public @Nullable String takeProblem() {
        final @Nullable String problem = lastProblem;
        lastProblem = null;
        return problem;
    }

    // ------------------------------------------------------------------ what T7 reports

    @Override
    public void onInvite(modelMeshCharter charter) {
        events.invited(this, charter);
        events.changed(this);
    }

    @Override
    public void onAnswer(String group, String member, boolean accepted) {
        events.changed(this);
    }

    @Override
    public void onCharter(modelMeshCharter charter) {
        events.changed(this);
    }

    @Override
    public void onMessage(modelMeshMessage message) {
        // a photo or a sound is told too (owner, 2026-12-13: « médias notifiés »); an edit stays silent
        final boolean told = modelMeshMessage.TEXT.equals(message.kind()) || VigilMedia.valid(message);
        if (told && !me.equals(message.author())) events.heard(this, message);
        events.shown();
    }

    @Override
    public void onMedia(String group, String author, long seq) {
        events.shown();
    }

    @Override
    public void onLink(String group, String member, boolean open) {
        if (open) {
            links.add(group + "\n" + member);
            troubles.remove(group + "\n" + member);
        } else {
            links.remove(group + "\n" + member);
        }
        events.shown();
    }

    @Override
    public void onGone(String group, String why) {
        lastProblem = why;
        events.changed(this);
    }

    /** Left or deleted from this device: the registry keeps that no group is held, and the screens read again. */
    @Override
    public void onLeft(String group, boolean deleted) {
        events.changed(this);
    }

    @Override
    public void onProblem(String group, String member, String reason) {
        lastProblem = reason;
        if (group != null && member != null && reason != null) troubles.put(group + "\n" + member, reason);
        events.shown();
    }
}
