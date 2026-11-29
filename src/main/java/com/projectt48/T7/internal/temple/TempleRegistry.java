package com.projectt48.T7.internal.temple;

import com.projectt48.T6.enums.enumWs;
import com.projectt48.T6.model.modelAlert;
import com.projectt48.T6.model.modelDeletedWs;
import com.projectt48.T6.model.modelGroup;
import com.projectt48.T6.model.modelInfoWs;
import com.projectt48.T6.model.modelKeyGroupUser;
import com.projectt48.T6.model.modelKeyPrivateUser;
import com.projectt48.T6.model.modelMessageWs;
import com.projectt48.T6.model.modelRegisteredGroupsWs;
import com.projectt48.T6.model.modelRemovedUserForGroupWs;
import com.projectt48.T6.model.modelReportedWsResponse;
import com.projectt48.T6.model.modelRequestGroupUserWs;
import com.projectt48.T6.model.modelUserUpdate;
import com.projectt48.T6.model.modelUserWs;
import com.projectt48.T7.api.clientT7;
import com.projectt48.T7.chat.TempleKey;
import com.projectt48.T7.host.Clock;
import com.projectt48.T7.host.Journal;
import com.projectt48.T7.internal.host.Journals;
import com.projectt48.T7.temple.TempleListener;
import com.projectt48.T7.temple.TempleRules;
import com.projectt48.T7.temple.TempleSession;
import com.projectt48.T7.temple.Temples;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

/** The {@link Temples}: T8's {@code InstanceStreams} before phase 4 of HiF T8-VERS-T7.md, without Android. */
public final class TempleRegistry implements Temples {

    private final Host host;
    private final Function<String, TempleListener> listeners;
    private final Executor worker;
    private final Executor writer;
    private final Clock clock;
    private final Journal journal;
    private final Function<String, TempleWire> wires;
    private final Predicate<String> originRefused;
    private final Predicate<String> visited;

    /** The streams wanted, by server; present from the opening until a wanted stop. */
    private final Map<String, Shrine> wanted = new ConcurrentHashMap<>();
    private volatile @Nullable String device;

    public TempleRegistry(Host host, Function<String, TempleListener> listeners, Executor worker, Executor writer,
                          Clock clock, Journal journal) {
        this(host, listeners, worker, writer, clock, journal, server -> new ClientWire(firstClient(host, server)),
                server -> {
                    final @Nullable clientT7 client = host.client(server);
                    return client != null && client.origin().refused();
                }, server -> true);
    }

    /**
     * The client a Shrine's stream opened on, kept once seen: its close still reaches it after the host forgot that
     * Shrine (a new visit builds a new client, and a new stream with it).
     */
    private static Supplier<clientT7> firstClient(Host host, String server) {
        final AtomicReference<@Nullable clientT7> seen = new AtomicReference<>();
        return () -> {
            final @Nullable clientT7 known = seen.get();
            if (known != null) return known;
            final @Nullable clientT7 now = host.client(server);
            if (now == null) throw new IllegalStateException("no client for " + server);
            seen.compareAndSet(null, now);
            return now;
        };
    }

    TempleRegistry(Host host, Function<String, TempleListener> listeners, Executor worker, Executor writer,
                   Clock clock, Journal journal, Function<String, TempleWire> wires, Predicate<String> originRefused,
                   Predicate<String> visited) {
        this.host = host;
        this.listeners = listeners;
        this.worker = worker;
        this.writer = writer;
        this.clock = clock;
        this.journal = journal;
        this.wires = wires;
        this.originRefused = originRefused;
        this.visited = visited;
    }

    // =====================================================================
    // The streams wanted
    // =====================================================================

    @Override
    public void sync(@Nullable String idMachine) {
        if (idMachine != null && !idMachine.isEmpty()) device = idMachine;
        worker.execute(() -> {
            final List<String> live = wantedNow();
            for (String server : new ArrayList<>(wanted.keySet())) if (!live.contains(server)) stop(server);
            if (device == null) return;
            for (String server : live) if (!wanted.containsKey(server)) open(server);
        });
    }

    @Override
    public boolean live(String server) {
        return wanted.containsKey(TempleKey.server(server));
    }

    @Override
    public void stop(String server) {
        final @Nullable Shrine shrine = wanted.remove(TempleKey.server(server));
        if (shrine == null) return;
        info(shrine.server, "flux arrêté");
        shrine.state.reset();
        shrine.session.stop();
    }

    @Override
    public void stopAll() {
        for (String server : new ArrayList<>(wanted.keySet())) stop(server);
    }

    @Override
    public @Nullable TempleSession session(String server) {
        final @Nullable Shrine shrine = wanted.get(TempleKey.server(server));
        return shrine == null ? null : shrine.session;
    }

    @Override
    public List<String> servers() {
        final List<String> open = new ArrayList<>();
        for (Shrine shrine : wanted.values()) if (shrine.state.keys != null) open.add(shrine.server);
        return open;
    }

    /** The Shrines the host wants now, by their id. */
    private List<String> wantedNow() {
        final List<String> live = new ArrayList<>();
        for (String server : host.wanted()) {
            if (server == null) continue;
            final String id = TempleKey.server(server);
            if (!live.contains(id)) live.add(id);
        }
        return live;
    }

    /** Opens a Shrine's stream: its session there first (it may log in), then the stream. On the worker. */
    private void open(String server) {
        final @Nullable String machine = device;
        if (machine == null || !visited.test(server)) return;
        final Shrine shrine = new Shrine(server);
        wanted.put(server, shrine);
        final @Nullable String refused = host.ensureOpen(server);
        final @Nullable String idUser = host.account(server);
        if (refused != null || idUser == null) {
            if (host.finalRefusal(refused)) {
                info(server, "pas de flux : session refusée (" + refused + "), définitivement");
                wanted.remove(server, shrine);
            } else {
                info(server, "pas de flux pour l'instant : " + (refused == null ? "aucun compte" : refused)
                        + " ; nouvel essai dans " + RETRY_MS / 1000 + " s");
                reopenLater(shrine);
            }
            return;
        }
        info(server, "ouverture du flux");
        shrine.session.connect(idUser, machine);
    }

    /** Opens the Shrine again after a while (its session there too), if it is still wanted. */
    private void reopenLater(Shrine shrine) {
        clock.schedule(() -> {
            if (!wanted.remove(shrine.server, shrine)) return;
            worker.execute(() -> {
                if (device != null && wantedNow().contains(shrine.server) && !wanted.containsKey(shrine.server)) {
                    open(shrine.server);
                }
            });
        }, RETRY_MS);
    }

    /** Is this Shrine still the stream wanted for its server? Another server at its address ends it for good. */
    private boolean keep(Shrine shrine) {
        if (wanted.get(shrine.server) != shrine) return false;
        if (originRefused.test(shrine.server)) {
            info(shrine.server, "un autre serveur répond à cette adresse : plus de flux");
            wanted.remove(shrine.server, shrine);
            return false;
        }
        return true;
    }

    // =====================================================================
    // What a Shrine's stream holds
    // =====================================================================

    private @Nullable ShrineState state(String server) {
        final @Nullable Shrine shrine = wanted.get(TempleKey.server(server));
        return shrine == null ? null : shrine.state;
    }

    @Override
    public boolean isOpen(String server) {
        final @Nullable ShrineState state = state(server);
        return state != null && state.keys != null;
    }

    @Override
    public @Nullable modelKeyPrivateUser keys(String server) {
        final @Nullable ShrineState state = state(server);
        return state == null ? null : state.keys;
    }

    @Override
    public boolean follows(String server, @Nullable String idGroup) {
        final @Nullable ShrineState state = state(server);
        return state != null && idGroup != null && state.connected.contains(idGroup);
    }

    @Override
    public @Nullable modelKeyGroupUser groupKey(String server, String idGroup) {
        final @Nullable ShrineState state = state(server);
        return state == null ? null : state.groupKey(idGroup);
    }

    @Override
    public @Nullable List<modelGroup> groups(String server) {
        final @Nullable ShrineState state = state(server);
        return state == null ? null : state.groups();
    }

    @Override
    public @Nullable String groupName(String server, @Nullable String idGroup) {
        final @Nullable ShrineState state = state(server);
        return state == null || idGroup == null ? null : state.groupNames.get(idGroup);
    }

    @Override
    public void connect(String server, List<modelGroup> followed) {
        final @Nullable Shrine shrine = wanted.get(TempleKey.server(server));
        if (shrine == null) return;
        final List<modelGroup> toRegister = shrine.state.toConnect(followed);
        if (!toRegister.isEmpty()) shrine.session.register(toRegister, "Temples.connect");
    }

    private void info(String server, String message) {
        Journals.info(journal, TAG, server + " : " + message);
    }

    // =====================================================================
    // One Shrine
    // =====================================================================

    /** One Shrine's stream: its state and its session, the same as the Sanctuary's in the Shrine mode. */
    private final class Shrine {
        final String server;
        final ShrineState state;
        final TempleCore session;

        Shrine(String server) {
            this.server = server;
            this.state = new ShrineState(server);
            this.session = new TempleCore(wires.apply(server), new ShrineHost(this), new ShrineEvents(this),
                    writer, clock, journal, attempt -> new ShrineRetry(clock, attempt, () -> keep(this)), server);
        }
    }

    /** What the session of a Shrine asks: its state, and the host for its account and its keys. */
    private final class ShrineHost implements TempleSession.Host {
        private final Shrine shrine;

        ShrineHost(Shrine shrine) {
            this.shrine = shrine;
        }

        @Override
        public @Nullable String account() {
            return host.account(shrine.server);
        }

        @Override
        public @Nullable String device() {
            return device;
        }

        @Override
        public String version() {
            return host.version();
        }

        @Override
        public boolean streamOpen() {
            return shrine.state.open;
        }

        @Override
        public void streamOpen(boolean open) {
            shrine.state.open = open;
        }

        @Override
        public @Nullable modelKeyPrivateUser keys() {
            return shrine.state.keys;
        }

        @Override
        public void keys(@Nullable modelKeyPrivateUser keys) {
            shrine.state.keys = keys;
        }

        /** A Shrine's stream only exists while the host's service runs: an attempt only opens a new stream. */
        @Override
        public boolean serviceListening() {
            return true;
        }

        @Override
        public void startService() {
            // never asked: serviceListening() is always true
        }

        @Override
        public boolean bubbleListening() {
            return false;
        }

        @Override
        public void opened() {
            shrine.state.reset();
        }

        @Override
        public void keysArrived(boolean renewal) {
            host.keysArrived(shrine.server, renewal);
        }

        @Override
        public void established(boolean restoreGroups) {
            // the host registers the groups when the keys come
        }

        @Override
        public void ended(enumWs flag) {
            shrine.state.reset();
        }

        @Override
        public void closing() {
            // nothing to leave: the Shrine's groups go with its stream
        }

        @Override
        public void closed() {
            shrine.state.reset();
        }

        @Override
        public void capacityRefused(@Nullable String reason) {
            info(shrine.server, "Temple plein (" + reason + ") : nouvel essai dans " + RETRY_MS / 1000 + " s");
        }

        @Override
        public void obsolete() {
            info(shrine.server, "cette version est refusée : plus de flux");
            wanted.remove(shrine.server, shrine);
        }

        @Override
        public void sessionLost() {
            shrine.state.reset();
            host.sessionLost(shrine.server);
            if (wanted.get(shrine.server) == shrine) reopenLater(shrine);
        }

        @Override
        public void keysRefused(boolean tell) {
            // tried again like a loss; the key lock journals it
        }

        @Override
        public boolean groupReady(String idGroup) {
            return shrine.state.connected.contains(idGroup);
        }
    }

    /** What a Shrine's stream brings: the groups connected there kept first, then the host's listener told. */
    private final class ShrineEvents implements TempleListener {
        private final Shrine shrine;
        private final TempleListener listener;

        ShrineEvents(Shrine shrine) {
            this.shrine = shrine;
            this.listener = listeners.apply(shrine.server);
        }

        @Override
        public void onResume(boolean resumed) {
            listener.onResume(resumed);
        }

        @Override
        public void onAlert(modelAlert alert) {
            listener.onAlert(alert);
        }

        @Override
        public void onNewGroup(modelGroup group) {
            listener.onNewGroup(group);
        }

        @Override
        public void onRegisteredGroups(modelRegisteredGroupsWs registered) {
            shrine.state.connected(host.account(shrine.server), registered);
            listener.onRegisteredGroups(registered);
        }

        @Override
        public void onUserRemoved(modelRemovedUserForGroupWs removed) {
            // the account's own departure there, from another of its devices: those groups are left here too
            if (removed != null && removed.getGroupsRemoved() != null
                    && TempleRules.ownDeparture(removed, host.account(shrine.server))) {
                for (String idGroup : removed.getGroupsRemoved().keySet()) {
                    if (idGroup != null) shrine.state.left(idGroup);
                }
            }
            listener.onUserRemoved(removed);
        }

        @Override
        public void onRegisteredUsers(List<modelUserWs> users) {
            listener.onRegisteredUsers(users);
        }

        @Override
        public void onMessage(enumWs flag, modelMessageWs message) {
            listener.onMessage(flag, message);
        }

        @Override
        public void onMessageDeleted(modelDeletedWs deleted) {
            listener.onMessageDeleted(deleted);
        }

        @Override
        public void onGroupDeleted(modelDeletedWs deleted) {
            final @Nullable String idGroup = deleted == null ? null : deleted.getIdGroup();
            if (idGroup != null) shrine.state.left(idGroup);
            listener.onGroupDeleted(deleted);
        }

        @Override
        public void onUserUpdate(modelUserUpdate update) {
            listener.onUserUpdate(update);
        }

        @Override
        public void onReport(modelReportedWsResponse report) {
            listener.onReport(report);
        }

        @Override
        public void onPrivateGroupAction(modelRequestGroupUserWs request) {
            listener.onPrivateGroupAction(request);
        }

        @Override
        public void onUnknownEvent(enumWs flag, modelInfoWs header, @Nullable String payload) {
            listener.onUnknownEvent(flag, header, payload);
        }
    }
}
