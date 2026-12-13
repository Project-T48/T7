package com.projectt48.T7.part;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.projectt48.T6.enums.enumIdentityDocument;
import com.projectt48.T6.model.mesh.modelIdentityDevice;
import com.projectt48.T6.model.mesh.modelMeshCharter;
import com.projectt48.T6.model.mesh.modelMeshMessage;
import com.projectt48.T6.model.mesh.modelMeshReceipt;
import com.projectt48.T6.model.mesh.modelMeshSignal;
import com.projectt48.T7.host.Journal;
import com.projectt48.T7.interfaces.meshListener;
import com.projectt48.T7.internal.host.Journals;
import com.projectt48.T7.internal.vigil.VigilEdits;
import com.projectt48.T7.internal.vigil.VigilMedia;
import com.projectt48.T7.interfaces.meshStore;
import com.projectt48.T7.interfaces.rtcEngine;
import com.projectt48.T7.records.iceServers;
import com.projectt48.T7.records.result;
import org.jspecify.annotations.Nullable;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.function.LongSupplier;

/**
 * The serverless groups on the phone (HiF SANS-SERVEUR.md): the device key and its certificate, the charters, who links
 * to whom, what travels over the links, the catching up. HiF only puts members in contact (it checks the charter of
 * each signal and keeps nothing); the messages go from phone to phone, signed by their author's device.
 *
 * <p>Linking: a member who arrives knocks at each other member; of two members, the one whose account sorts first
 * offers, the other answers (a knock that comes back, {@code back}, makes the first one offer). Over a new link both
 * sides say hello: their certificate, their charter, and for each author the number up to which they hold every
 * message; then each sends the other what it lacks (history {@code catchUp} only).
 *
 * <p>Threads: what comes from the stream and from WebRTC is handled on {@code events}, one at a time, under the lock of
 * this object; what the host asks takes the lock directly. WebRTC never waits on this lock.
 */
public final class meshNetwork {

    /** How long before its end the device certificate is renewed. */
    static final long RENEW_BEFORE = 3L * 24 * 3600 * 1000;
    /** The technical ceiling of HiF: every member links to every other one. */
    public static final int MAX_MEMBERS = 12;
    /** The longest text of a message. */
    public static final int MAX_TEXT = 4000;
    /** How long a refusal to give the relay (« off ») is believed before asking again. */
    static final long ICE_OFF_MILLIS = 5 * 60_000L;
    /** Unknown server keys are asked again at most this often. */
    static final long KEYS_MILLIS = 10 * 60_000L;
    /** The longest wait for the relay test of the engine (it gathers for 10 s at most). */
    static final long PROBE_SECONDS = 15;

    /** What T7 asks HiF: the route {@code mesh} and the stream. */
    public interface server {
        /** STUN and the relay; failure {@code off} when HiF's relay is off. */
        result<iceServers> ice();

        /** The certificate of this device key. */
        result<String> certify(String nameT8, String publicKey);

        /**
         * A new group: its receipt; failure {@code exists} while this account's group exists. {@code request} is the id
         * this device chose for the creation: asked again with the same id, HiF gives the same group back (an answer
         * lost on the way leaves no group this device never got).
         */
        result<created> create(String request);

        /** Deletes this account's group: when; failure {@code none} when it has none. */
        result<Long> delete();

        /** The public keys of HiF, by kid. */
        result<Map<String, String>> keys();

        /**
         * What the media of the Vigils may be on this HiF (owner, 2026-12-13), as its last answer with the keys or the
         * relay said; the defaults before any.
         */
        default mediaRules media() {
            return mediaRules.DEFAULTS;
        }

        /** Sends a signal over the stream; false when the stream is not open. */
        boolean signal(modelMeshSignal signal);

        /**
         * Tells HiF whether this device reached its relay (route {@code mesh}, action {@code relay}): true when HiF now
         * judges the relay unreachable for everyone.
         */
        default result<Boolean> relay(boolean reachable) {
            return result.success(Boolean.FALSE);
        }
    }

    /** A group HiF created. */
    public record created(String group, String receipt, double cost, long iat) {
    }

    private final String me;
    private final String nameT8;
    private final server hif;
    private final meshStore store;
    private final rtcEngine engine;
    private final meshListener listener;
    private final Executor events;
    private final LongSupplier clock;
    private final Journal journal;
    private final SecureRandom random = new SecureRandom();

    /** The path of a link: both ways, ICE choosing (the direct first, the relay when it fails). */
    static final String PATH_BOTH = "both";
    /** The path of a link: direct only, no relay server given to WebRTC and no relay candidate taken. */
    static final String PATH_DIRECT = "direct";
    /** The path of a link: the relay only, the address of this device hidden. */
    static final String PATH_RELAY = "relay";

    /** The journal channel of the serverless groups (Logcat tag on Android). */
    public static final String TAG = "T7Mesh";

    private volatile boolean allowDirect;
    /**
     * With the direct links allowed, the relay of HiF is taken when the direct cannot be made (owner, 2026-12-08: « une
     * petite case […] permettre le rattrapage si le direct n'est pas disponible »); without it, never the relay.
     */
    private volatile boolean relayFallback;
    /** « Qui peut m'inviter » (owner, 2026-12-08): {@code false} declines every new invitation at once. */
    private volatile boolean acceptInvitations = true;
    private boolean started;
    private meshDocument.@Nullable key device;
    private @Nullable String certificate;
    private final Map<String, byte[]> serverKeys = new HashMap<>();
    private long keysAskedAt = Long.MIN_VALUE / 2;
    private @Nullable iceServers ice;
    private long iceOffUntil;
    /** When {@link #ice} was asked of HiF: credentials asked during a relay test are not asked again. */
    private long iceAskedAt;
    private final Map<String, group> groups = new LinkedHashMap<>();
    private final Map<String, String> invitations = new LinkedHashMap<>();
    /** The groups this device left or declined since it started: a knock does not bring them back as invitations. */
    private final java.util.Set<String> refusedGroups = new java.util.HashSet<>();
    /**
     * The id of the creation asked and not answered yet: sent again until HiF answers with a group, so that a creation
     * HiF made but whose answer was lost (a 500, a cut) comes back instead of {@code exists}.
     */
    private @Nullable String pendingCreation;

    /**
     * How long an invitation waits for its answer (owner, 2026-12-07: « une liste en attente », an invitation expires
     * after 24 h without answer): the invitee no longer shows it, the creator takes the person out of the charter.
     */
    public static final long INVITATION_MS = 24L * 60 * 60 * 1000;
    /**
     * The kind of the message a member publishes when it accepts (2026-12-07): signed by its device, it reaches the
     * other members by the links and the catching up, and tells them the person is in, not only invited. An older T7
     * drops a kind it does not know.
     */
    static final String JOIN = "join";
    /** The invitations of this account: when this device first saw each one, by group. */
    private final Map<String, Long> invitedAt = new HashMap<>();
    /** The creator's invitations not answered yet: by group, the person and when it was invited. */
    private final Map<String, Map<String, Long>> pendingSince = new HashMap<>();
    /** The members known to have accepted, by group (a join, a text, a link opened, the creator's ACCEPT). */
    private final Map<String, java.util.Set<String>> joined = new HashMap<>();

    /** The bytes waiting on a data channel above which no more media piece is sent until it drains. */
    static final long BUFFERED_MAX = 256 * 1024;
    /** The media pieces one link may have waiting: about 7 MB, a newcomer's catching up of photos. */
    static final int OUTGOING_MAX = 600;
    /** The media this device asks for at most when a link opens: the latest ones. */
    static final int WANTS_AT_OPEN = 20;
    /** A media asked is not asked again from the same link before this. */
    static final long WANT_AGAIN_MS = 60_000;
    /** Media being put together at once; a piece of another one waits for its next asking. */
    static final int ASSEMBLIES_MAX = 8;
    /** A media whose pieces stopped coming is dropped after this. */
    static final long ASSEMBLY_MS = 120_000;

    /** A media whose pieces are coming: the signed size and digest, the pieces got. */
    private static final class assembly {
        final VigilMedia.Media media;
        final byte[][] pieces;
        int got;
        long last;

        assembly(VigilMedia.Media media, long now) {
            this.media = media;
            this.pieces = new byte[media.pieces()][];
            this.last = now;
        }
    }

    /** The media being put together, by group, author and number. */
    private final Map<String, assembly> assemblies = new HashMap<>();
    /** When a media was last asked, by group, author, number and link. */
    private final Map<String, Long> wantedAt = new HashMap<>();

    /**
     * What the media of the Vigils may be on a HiF (section {@code contents}): the largest size, and whether photos and
     * sounds are offered at all.
     */
    public record mediaRules(int maxBytes, boolean images, boolean sounds) {

        /** Before HiF said anything: 512 KB, photos and sounds. */
        public static final mediaRules DEFAULTS = new mediaRules(VigilMedia.MAX_BYTES, true, true);

        /** Does this HiF offer this kind of media ({@code "image"} or {@code "sound"})? */
        public boolean offers(String type) {
            return VigilMedia.IMAGE.equals(type) ? images : VigilMedia.SOUND.equals(type) && sounds;
        }
    }

    /** What the media may be on this HiF, as it last said ({@link server#media}). */
    public mediaRules mediaRules() {
        return hif.media();
    }

    /** A group held on this device. */
    private static final class group {
        String compact;
        modelMeshCharter charter;
        final Map<String, link> links = new HashMap<>();

        group(String compact, modelMeshCharter charter) {
            this.compact = compact;
            this.charter = charter;
        }
    }

    /** A link with one member of one group. */
    private static final class link {
        final String peer;
        final String id;
        final boolean offerer;
        rtcEngine.@Nullable peer rtc;
        /** {@link #PATH_BOTH}, {@link #PATH_DIRECT} or {@link #PATH_RELAY}. */
        String path = PATH_BOTH;
        boolean open;
        boolean answered;
        /** The certificate the member presented in its hello, once checked. */
        @Nullable String peerCertificate;
        /** The pieces of media asked by the member, sent at the pace of the link ({@link #drain}). */
        final java.util.ArrayDeque<String> outgoing = new java.util.ArrayDeque<>();

        link(String peer, String id, boolean offerer) {
            this.peer = peer;
            this.id = id;
            this.offerer = offerer;
        }
    }

    /**
     * @param me     this account
     * @param nameT8 this installation, written in the device certificate
     * @param events where the signals and the WebRTC events are handled, one at a time
     */
    public meshNetwork(String me, String nameT8, server hif, meshStore store, rtcEngine engine, meshListener listener,
                       Executor events, LongSupplier clock) {
        this(me, nameT8, hif, store, engine, listener, events, clock, Journal.SILENT);
    }

    /**
     * @param journal where every step of the linking is written ({@link #TAG}): the signals sent and received, why one
     *                is dropped, the relay asked, each link opened, failed or closed (bug of 2026-12-07: an unreachable
     *                relay closed every link without a word anywhere)
     */
    public meshNetwork(String me, String nameT8, server hif, meshStore store, rtcEngine engine, meshListener listener,
                       Executor events, LongSupplier clock, Journal journal) {
        this.journal = journal;
        this.me = me;
        this.nameT8 = nameT8;
        this.hif = hif;
        this.store = store;
        this.engine = engine;
        this.listener = listener;
        this.events = events;
        this.clock = clock;
    }

    // ================================================================== what the host asks

    /** Reads the groups this device holds; the links come when the stream is open ({@link #online}). */
    public synchronized void start() {
        if (started) return;
        started = true;
        final byte[] seed = store.deviceSeed();
        if (seed != null) device = meshDocument.key.of(seed);
        certificate = store.certificate();
        for (Map.Entry<String, String> known : store.serverKeys().entrySet()) {
            try {
                serverKeys.put(known.getKey(), meshDocument.fromBase64url(known.getValue()));
            } catch (IllegalArgumentException ignored) {
                // a damaged entry: asked again when needed
            }
        }
        for (String compact : store.charters()) {
            final modelMeshCharter charter = readCharter(compact);
            if (charter != null && charter.members().contains(me)) {
                groups.put(charter.group(), new group(compact, charter));
            }
        }
    }

    /**
     * The path the open link with {@code member} took ({@link rtcEngine#ROUTE_DIRECT} or {@link rtcEngine#ROUTE_RELAY});
     * {@code null} when no link is open or the engine cannot tell.
     */
    public synchronized @Nullable String route(String groupId, String member) {
        final group held = groups.get(groupId);
        final link current = held == null ? null : held.links.get(member);
        return current == null || !current.open || current.rtc == null ? null : current.rtc.route();
    }

    /** Lets the links go direct (the device address shown to the member) when the member allows it too. */
    public void allowDirect(boolean allow) {
        this.allowDirect = allow;
    }

    /**
     * With the direct links allowed: {@code true} takes the relay of HiF when the direct cannot be made with a member,
     * {@code false} never (owner, 2026-12-08: the link follows what was asked, « jamais de relais »).
     */
    public void relayFallback(boolean fallback) {
        this.relayFallback = fallback;
    }

    /** Does this device accept links through the relay? Always without the direct; with it, only with the fallback. */
    private boolean acceptsRelay() {
        return !allowDirect || relayFallback;
    }

    /**
     * The path of a link (owner, 2026-12-08: the connection follows what each phone asked). The direct needs both
     * phones to allow it (each one's address is shown to the other); the relay needs both to accept it (everything
     * passes through HiF). {@code null} when nothing fits: one only accepts the direct, the other only the relay.
     */
    static @Nullable String path(boolean myDirect, boolean myRelay, boolean peerDirect, boolean peerRelay) {
        final boolean direct = myDirect && peerDirect;
        final boolean relay = myRelay && peerRelay;
        if (direct && relay) return PATH_BOTH;
        if (direct) return PATH_DIRECT;
        if (relay) return PATH_RELAY;
        return null;
    }

    /** Why there is no path with a member: it only accepts the direct, or only the relay. */
    private static String noPath(boolean myDirect, boolean peerDirect) {
        return peerDirect && !myDirect ? "direct-only" : "relay-only";
    }

    /** The relay candidates out of a description: a direct-only link takes none, even from an older member. */
    static String withoutRelay(String sdp) {
        final StringBuilder kept = new StringBuilder();
        for (String line : sdp.split("\r\n", -1)) {
            if (line.startsWith("a=candidate:") && line.contains(" typ relay")) continue;
            if (kept.length() > 0) kept.append("\r\n");
            kept.append(line);
        }
        return kept.toString();
    }

    /** STUN only, never the relay: the device learns its public address and nothing passes through HiF. */
    private static @Nullable iceServers stunOnly(@Nullable iceServers servers) {
        if (servers == null) return null;
        final List<String> stun = new ArrayList<>();
        for (String url : servers.urls()) if (url.startsWith("stun:")) stun.add(url);
        return stun.isEmpty() ? null : new iceServers(stun, servers.username(), servers.credential(), servers.expiresAt());
    }

    /**
     * « Qui peut m'inviter » (owner, 2026-12-08): {@code false} for « personne » declines every new invitation as it
     * arrives, without showing it (the creator gets the refusal and frees the place); the invitations already waiting
     * stay to be answered.
     */
    public void acceptInvitations(boolean accept) {
        this.acceptInvitations = accept;
    }

    /** The charters of the groups this device holds. */
    public synchronized List<modelMeshCharter> groups() {
        final List<modelMeshCharter> charters = new ArrayList<>();
        for (group held : groups.values()) charters.add(held.charter);
        return charters;
    }

    /**
     * The invitations waiting for an answer, the oldest first; one older than {@link #INVITATION_MS} is gone. They stay
     * while this account holds a group (owner, 2026-12-07: « une liste avec mise en attente »): {@link #acceptInstead}
     * leaves that group and joins.
     */
    public synchronized List<modelMeshCharter> invitations() {
        final long now = clock.getAsLong();
        final List<modelMeshCharter> charters = new ArrayList<>();
        for (Map.Entry<String, String> entry : new ArrayList<>(invitations.entrySet())) {
            final long seen = invitedAt.computeIfAbsent(entry.getKey(), group -> now);
            if (now - seen >= INVITATION_MS) {
                log("invitation à " + entry.getKey() + " expirée (" + (now - seen) / 3_600_000 + " h sans réponse)");
                invitations.remove(entry.getKey());
                invitedAt.remove(entry.getKey());
                continue;
            }
            final modelMeshCharter charter = readCharter(entry.getValue());
            if (charter != null) charters.add(charter);
        }
        return charters;
    }

    /** When the invitation to this group stops waiting, or 0 when there is none. */
    public synchronized long invitationExpiresAt(String groupId) {
        final Long seen = invitations.containsKey(groupId) ? invitedAt.get(groupId) : null;
        return seen == null ? 0 : seen + INVITATION_MS;
    }

    /**
     * The people of a held group invited and not in yet (owner, 2026-12-07: « en attente à part »): in its charter, so
     * that their place is kept in the limit, but no join, text, link or acceptance of theirs was seen. The creator may
     * cancel the invitation ({@link #remove}); after {@link #INVITATION_MS} it goes by itself.
     */
    public synchronized List<String> pending(String groupId) {
        final group held = groups.get(groupId);
        final List<String> waiting = new ArrayList<>();
        if (held == null) return waiting;
        final java.util.Set<String> in = in(held);
        for (String member : held.charter.members()) {
            if (!in.contains(member)) waiting.add(member);
        }
        return waiting;
    }

    /**
     * When this person was invited to a held group, from this device since it started; 0 when it is not pending or the
     * invitation is older than the start (its time is not kept: such a person is never taken out by itself, a member
     * that accepted while this device was away must not be).
     */
    public synchronized long pendingSince(String groupId, String account) {
        if (!pending(groupId).contains(account)) return 0;
        final Map<String, Long> waiting = pendingSince.get(groupId);
        final Long since = waiting == null ? null : waiting.get(account);
        return since == null ? 0 : since;
    }

    /** Whether this member of a held group is in (accepted), not only invited. */
    public synchronized boolean joined(String groupId, String member) {
        final group held = groups.get(groupId);
        return held != null && held.charter.members().contains(member) && in(held).contains(member);
    }

    /** The members of a held group known to be in: this account, the creator, and whoever showed it accepted. */
    private java.util.Set<String> in(group held) {
        final String groupId = held.charter.group();
        final java.util.Set<String> in = new java.util.HashSet<>(joined.getOrDefault(groupId, java.util.Set.of()));
        in.add(me);
        in.add(held.charter.creator());
        in.addAll(store.held(groupId).keySet());
        for (link current : held.links.values()) if (current.open) in.add(current.peer);
        // invited again after leaving (2026-12-07, hif-alpha: Cleo's old texts made her « in » at once): a person this
        // creator invited and not seen accepting since is waiting, whatever it wrote before
        final Map<String, Long> waiting = pendingSince.get(groupId);
        if (waiting != null) in.removeAll(waiting.keySet());
        return in;
    }

    private void markJoined(String groupId, String member) {
        if (joined.computeIfAbsent(groupId, group -> new java.util.HashSet<>()).add(member)) {
            log(shortId(member) + " est dans " + groupId);
        }
        final Map<String, Long> waiting = pendingSince.get(groupId);
        if (waiting != null) waiting.remove(member);
    }

    /** Creates a group without the law-level rule. */
    public result<modelMeshCharter> create(String history) {
        return create(history, false);
    }

    /**
     * Creates a group: HiF takes the price and signs the receipt; this account is its only member. One group per
     * account, created or joined (owner, 2026-11-15): {@code one} while this device holds a group; HiF refuses with
     * {@code exists} while this account's group exists, {@link #delete()} first.
     *
     * @param history {@link modelMeshCharter#CATCH_UP} or {@link modelMeshCharter#DIRECT}
     * @param level   the creator's optional rule: each member's law level at least the creator's (HiF checks it)
     * @return failure {@code relay} too when this device could not reach HiF's relay ({@link #relayCheck})
     */
    public result<modelMeshCharter> create(String history, boolean level) {
        synchronized (this) {
            if (!groups.isEmpty()) return result.failure("one");
        }
        final String relay = relayCheck();
        if (relay != null) return result.failure(relay);
        return createChecked(history, level);
    }

    private synchronized result<modelMeshCharter> createChecked(String history, boolean level) {
        if (!modelMeshCharter.CATCH_UP.equals(history) && !modelMeshCharter.DIRECT.equals(history)) {
            return result.failure("history");
        }
        if (!groups.isEmpty()) return result.failure("one");
        final String problem = ensureCertificate();
        if (problem != null) return result.failure(problem);
        if (pendingCreation == null) pendingCreation = newId() + newId();
        final result<created> receipt = hif.create(pendingCreation);
        // kept on any failure: HiF gives back the same group only to the request that made it
        if (!receipt.successful() || receipt.value() == null) return result.failure(receipt.reason());
        pendingCreation = null;
        final created made = receipt.value();
        final modelMeshCharter charter = new modelMeshCharter(made.group(), me, 1, List.of(me), history,
                made.receipt(), certificate, clock.getAsLong(), level);
        final group held = new group(sign(charter), charter);
        groups.put(charter.group(), held);
        store.charter(charter.group(), held.compact);
        return result.success(charter);
    }

    /** The creator invites an account: a new revision of the charter, sent to the invitee. */
    public synchronized result<modelMeshCharter> invite(String groupId, String account) {
        final group held = groups.get(groupId);
        if (held == null || !me.equals(held.charter.creator())) return result.failure("creator");
        if (account == null || account.isBlank() || held.charter.members().contains(account)) {
            return result.failure("member");
        }
        if (held.charter.members().size() >= MAX_MEMBERS) return result.failure("limit");
        final String problem = ensureCertificate();
        if (problem != null) return result.failure(problem);
        final List<String> members = new ArrayList<>(held.charter.members());
        members.add(account);
        revise(held, members);
        pendingSince.computeIfAbsent(groupId, group -> new HashMap<>()).put(account, clock.getAsLong());
        if (!signal(new modelMeshSignal(held.compact, null, account, modelMeshSignal.INVITE, ""))) {
            return result.failure("stream");
        }
        return result.success(held.charter);
    }

    /** The creator takes a member out: a new revision, and the member is told (with the revision it was in). */
    public synchronized result<modelMeshCharter> remove(String groupId, String account) {
        final group held = groups.get(groupId);
        if (held == null || !me.equals(held.charter.creator())) return result.failure("creator");
        if (me.equals(account) || !held.charter.members().contains(account)) return result.failure("member");
        final String problem = ensureCertificate();
        if (problem != null) return result.failure(problem);
        final String before = held.compact;
        // a person invited and not in yet: its invitation is cancelled (owner, 2026-12-07), not a member taken out
        final boolean invited = !in(held).contains(account);
        final List<String> members = new ArrayList<>(held.charter.members());
        members.remove(account);
        revise(held, members);
        final Map<String, Long> waiting = pendingSince.get(groupId);
        if (waiting != null) waiting.remove(account);
        final java.util.Set<String> in = joined.get(groupId);
        if (in != null) in.remove(account);
        log((invited ? "invitation de " + shortId(account) + " annulée" : shortId(account) + " retiré") + " de "
                + groupId);
        signal(new modelMeshSignal(before, null, account, modelMeshSignal.BYE, bye(invited ? "cancelled" : "removed")));
        close(held, account);
        return result.success(held.charter);
    }

    /**
     * Joins a group this account was invited to; the links follow. One group per account: {@code one} while this
     * device holds a group (the invitation stays, to be accepted once the connection to that group is closed).
     */
    public result<modelMeshCharter> accept(String groupId) {
        synchronized (this) {
            if (!groups.isEmpty()) return result.failure("one");
            if (!invitations.containsKey(groupId)) return result.failure("invitation");
        }
        final String relay = relayCheck();
        if (relay != null) return result.failure(relay);
        return acceptChecked(groupId);
    }

    private synchronized result<modelMeshCharter> acceptChecked(String groupId) {
        if (!groups.isEmpty()) return result.failure("one");
        final String compact = invitations.remove(groupId);
        final modelMeshCharter charter = compact == null ? null : readCharter(compact);
        if (charter == null || !charter.members().contains(me)) return result.failure("invitation");
        final String problem = ensureCertificate();
        if (problem != null) return result.failure(problem);
        final group held = new group(compact, charter);
        groups.put(groupId, held);
        invitedAt.remove(groupId);
        store.charter(groupId, compact);
        signal(new modelMeshSignal(compact, null, charter.creator(), modelMeshSignal.ACCEPT, ""));
        // the other members learn that this account is in, not only invited: by the links and the catching up
        publish(held, JOIN, "");
        listener.onCharter(charter);
        knockAll(held);
        return result.success(charter);
    }

    /**
     * Leaves the group this device holds, or deletes it when this account created it, then joins the group it was
     * invited to (owner, 2026-12-07: « Quitter mon groupe et rejoindre »). One group per account, as before.
     *
     * @return the failure of the leaving or of the deletion (the group is kept, the invitation too), else what
     * {@link #accept} gives
     */
    public result<modelMeshCharter> acceptInstead(String groupId) {
        synchronized (this) {
            if (!invitations.containsKey(groupId)) return result.failure("invitation");
            for (group held : new ArrayList<>(groups.values())) {
                final String current = held.charter.group();
                final boolean mine = me.equals(held.charter.creator());
                log("rejoindre " + groupId + " : " + (mine ? "suppression" : "départ") + " de " + current + " d'abord");
                final result<Boolean> left = mine ? delete() : leave(current);
                if (!left.successful()) return result.failure(left.reason());
            }
        }
        return accept(groupId);
    }

    /** Does not join a group this account was invited to. */
    public synchronized void decline(String groupId) {
        refusedGroups.add(groupId);
        invitedAt.remove(groupId);
        final String compact = invitations.remove(groupId);
        final modelMeshCharter charter = compact == null ? null : readCharter(compact);
        if (charter != null) {
            signal(new modelMeshSignal(compact, null, charter.creator(), modelMeshSignal.DECLINE, ""));
        }
    }

    /**
     * Leaves a group. A member says so to every member (and leaves a signed note that reaches an absent creator by
     * the catching up); for the creator, leaving is {@link #delete() deleting} the group.
     *
     * @return failure {@code group} when this device does not hold it, or the reason of the deletion
     */
    public synchronized result<Boolean> leave(String groupId) {
        final group held = groups.get(groupId);
        if (held == null) return result.failure("group");
        if (me.equals(held.charter.creator())) return delete();
        refusedGroups.add(groupId);
        if (device != null && certificate != null) publish(held, modelMeshMessage.LEAVE, "");
        for (String member : held.charter.members()) {
            if (!member.equals(me)) {
                signal(new modelMeshSignal(held.compact, null, member, modelMeshSignal.BYE, bye("left")));
            }
        }
        forget(held);
        listener.onLeft(groupId, false);
        return result.success(true);
    }

    /**
     * Deletes the group this account created, so that it may create another one (owner, 2026-11-15: one at a time,
     * deleted before another is created). The members are told first, by a {@code bye} « closed » that HiF still
     * passes and keeps for a device that just dropped; then HiF deletes it, and a member not reached learns it at its
     * next contact ({@code deleted}). Works also when this device lost the group: HiF holds it until then.
     *
     * @return success when HiF holds no group of this account any more ({@code none} included); else HiF's reason,
     * and the group stays here so that the deletion can be tried again
     */
    public synchronized result<Boolean> delete() {
        final List<group> mine = new ArrayList<>();
        for (group held : groups.values()) {
            if (me.equals(held.charter.creator())) mine.add(held);
        }
        for (group held : mine) {
            for (String member : held.charter.members()) {
                if (!member.equals(me)) {
                    signal(new modelMeshSignal(held.compact, null, member, modelMeshSignal.BYE, bye("closed")));
                }
            }
        }
        final result<Long> deleted = hif.delete();
        // « none »: HiF holds no group of this account (deleted already, or revoked): this device catches up
        if (!deleted.successful() && !"none".equals(deleted.reason())) return result.failure(deleted.reason());
        for (group held : mine) {
            refusedGroups.add(held.charter.group());
            forget(held);
            listener.onLeft(held.charter.group(), true);
        }
        return result.success(true);
    }

    /** Sends a text to the group: kept here, and sent to every member linked now. */
    public synchronized result<modelMeshMessage> send(String groupId, String text) {
        final group held = groups.get(groupId);
        if (held == null) return result.failure("group");
        if (text == null || text.isEmpty() || text.length() > MAX_TEXT) return result.failure("text");
        final String problem = ensureCertificate();
        if (problem != null) return result.failure(problem);
        return result.success(publish(held, modelMeshMessage.TEXT, text));
    }

    /**
     * The author changes one of their texts (owner, 2026-12-13: « Modifier + historique »): a signed edit, kept and sent
     * like a message, caught up like the others; the text as written stays kept, the sheet shows every version.
     *
     * @param seq the number of the text, one of this account's
     */
    public synchronized result<modelMeshMessage> edit(String groupId, long seq, String text) {
        final group held = groups.get(groupId);
        if (held == null) return result.failure("group");
        if (text == null || text.isEmpty() || text.length() > MAX_TEXT) return result.failure("text");
        if (!ownText(groupId, seq)) return result.failure("message");
        final String problem = ensureCertificate();
        if (problem != null) return result.failure(problem);
        return result.success(publish(held, VigilEdits.KIND, VigilEdits.body(seq, text)));
    }

    /**
     * Sends a photo or a short sound to the group (owner, 2026-12-13: « Téléphone à téléphone »): a signed message
     * names its type, size and digest; the bytes stay on this device and go to each member who asks for them, in
     * pieces, at the pace of the link. The host compresses them before and checks the circle allows them; this HiF's
     * size and switches ({@link #mediaRules}) apply.
     *
     * @param type {@code "image"} or {@code "sound"}
     * @param mime the format of the bytes ({@code image/…} or {@code audio/…})
     */
    public synchronized result<modelMeshMessage> sendMedia(String groupId, String type, String mime, byte[] bytes) {
        final group held = groups.get(groupId);
        if (held == null) return result.failure("group");
        final mediaRules rules = hif.media();
        if (!rules.offers(type)) return result.failure("media-off");
        if (bytes == null || !VigilMedia.allowed(type, mime, bytes.length, rules.maxBytes())) {
            return result.failure("media");
        }
        final String problem = ensureCertificate();
        if (problem != null) return result.failure(problem);
        final long seq = store.held(held.charter.group()).getOrDefault(me, 0L) + 1;
        // kept before the message goes: a member who asks at once finds them
        store.media(held.charter.group(), me, seq, bytes);
        return result.success(publish(held, VigilMedia.KIND, VigilMedia.body(type, mime, bytes)));
    }

    /** Is the message {@code seq} of this account in this group a text this device keeps? */
    private boolean ownText(String groupId, long seq) {
        if (seq < 1) return false;
        final List<String[]> kept = store.messagesAfter(groupId, me, seq - 1);
        if (kept.isEmpty()) return false;
        try {
            final modelMeshMessage message = meshDocument.parse(kept.get(0)[0])
                    .requireType(enumIdentityDocument.meshMessage).content(modelMeshMessage.class);
            return message.seq() == seq && modelMeshMessage.TEXT.equals(message.kind());
        } catch (meshDocument.refused | IllegalArgumentException unreadable) {
            return false;
        }
    }

    /** The creator names the group (the name travels between members only). */
    public synchronized result<modelMeshMessage> rename(String groupId, String name) {
        final group held = groups.get(groupId);
        if (held == null || !me.equals(held.charter.creator())) return result.failure("creator");
        if (name == null || name.isBlank() || name.length() > 120) return result.failure("name");
        final String problem = ensureCertificate();
        if (problem != null) return result.failure(problem);
        return result.success(publish(held, modelMeshMessage.NAME, name.strip()));
    }

    /** Closes every link (the account signs out, the application stops). */
    public synchronized void stop() {
        for (group held : groups.values()) {
            for (String peer : new ArrayList<>(held.links.keySet())) close(held, peer);
        }
    }

    /**
     * Asks HiF whether each group still stands, through a knock that changes nothing (a knock that comes back): a
     * group HiF refuses (its creator deleted it, or lost the right) is deleted. The host calls it now and then
     * ({@code api.mesh} every 30 minutes): linked members do not go through HiF otherwise.
     */
    public void check() {
        events.execute(() -> {
            synchronized (meshNetwork.this) {
                expireInvitations();
                for (group held : groups.values()) {
                    for (link current : held.links.values()) drain(current);
                }
                for (group held : new ArrayList<>(groups.values())) {
                    String member = null;
                    for (String candidate : held.charter.members()) {
                        if (candidate.equals(me)) continue;
                        final link current = held.links.get(candidate);
                        if (member == null || (current != null && current.open)) member = candidate;
                        if (current != null && current.open) break;
                    }
                    if (member != null) knock(held, member, true);
                }
            }
        });
    }

    /**
     * The creator takes out the people invited more than {@link #INVITATION_MS} ago who never answered (owner,
     * 2026-12-07); the invitee's own list drops them too ({@link #invitations}).
     */
    void expireInvitations() {
        final long now = clock.getAsLong();
        for (group held : new ArrayList<>(groups.values())) {
            if (!me.equals(held.charter.creator())) continue;
            final String groupId = held.charter.group();
            for (String account : pending(groupId)) {
                final long since = pendingSince(groupId, account);
                if (since > 0 && now - since >= INVITATION_MS) {
                    log("invitation de " + shortId(account) + " à " + groupId + " expirée sans réponse");
                    remove(groupId, account);
                }
            }
        }
    }

    // ================================================================== what comes from the stream

    /** The stream is open and signed: knock at the members not linked. */
    public void online() {
        events.execute(() -> {
            synchronized (meshNetwork.this) {
                // HiF may have restarted: its relay draws a new secret at each start, and the credentials kept would
                // be refused (2026-12-07, hif-alpha: « aucun candidat relais » right after a restart)
                if (ice != null) log("flux rouvert : identifiants du relais oubliés, redemandés au prochain lien");
                ice = null;
                iceOffUntil = 0;
                final String missing = ensureCertificate();
                if (missing == null) {
                    log("flux ouvert et signé : on frappe aux membres de " + groups.size() + " groupe(s)");
                    for (group held : new ArrayList<>(groups.values())) knockAll(held);
                } else {
                    warn("flux ouvert, mais pas de certificat d'appareil : " + missing + " ; aucun lien tenté");
                }
            }
        });
    }

    /** A signal HiF passed on: handled in order, on {@code events}. */
    public void receive(modelMeshSignal signal) {
        if (signal == null) return;
        events.execute(() -> {
            synchronized (meshNetwork.this) {
                handle(signal);
            }
        });
    }

    private void handle(modelMeshSignal signal) {
        final String from = signal.from();
        final modelMeshCharter charter = readCharter(signal.charter());
        if (from == null || signal.kind() == null || charter == null) {
            warn("signal " + signal.kind() + " de " + shortId(from) + " ignoré : charte illisible ou incomplète");
            return;
        }
        final group held = groups.get(charter.group());
        log("reçu " + signal.kind() + " de " + shortId(from) + " pour " + charter.group()
                + (held == null ? " (groupe non tenu ici)" : ""));
        final JsonObject body = json(signal.body());
        switch (signal.kind()) {
            case modelMeshSignal.INVITE -> {
                if (!from.equals(charter.creator()) || !charter.members().contains(me)) return;
                if (held != null) {
                    adopt(held, signal.charter(), charter);
                } else if (!acceptInvitations && !invitations.containsKey(charter.group())) {
                    log("invitation de " + shortId(from) + " pour " + charter.group()
                            + " refusée d'office (« Qui peut m'inviter » : personne)");
                    refusedGroups.add(charter.group());
                    signal(new modelMeshSignal(signal.charter(), null, from, modelMeshSignal.DECLINE, ""));
                } else {
                    refusedGroups.remove(charter.group());
                    invitations.put(charter.group(), signal.charter());
                    invitedAt.putIfAbsent(charter.group(), clock.getAsLong());
                    log("invitation reçue de " + shortId(from) + " pour " + charter.group());
                    listener.onInvite(charter);
                }
            }
            case modelMeshSignal.ACCEPT, modelMeshSignal.DECLINE -> {
                if (held == null || !me.equals(held.charter.creator())) return;
                final boolean accepted = modelMeshSignal.ACCEPT.equals(signal.kind());
                if (accepted && held.charter.members().contains(from)) markJoined(held.charter.group(), from);
                listener.onAnswer(held.charter.group(), from, accepted);
                if (!accepted) remove(held.charter.group(), from);
            }
            case modelMeshSignal.KNOCK -> {
                if (held == null) {
                    // a group this account was in and left while the knocker was away (2026-12-07, hif-alpha: Cleo
                    // left Big Essai's group while its creator was unreachable, and stayed a member there for good):
                    // the departure is said again, and the creator takes this account out
                    if (flag(body, "in") && charter.members().contains(me) && charter.members().contains(from)) {
                        log("frappe de " + shortId(from) + " pour " + charter.group()
                                + ", groupe quitté ici : départ redit");
                        refusedGroups.add(charter.group());
                        invitations.remove(charter.group());
                        invitedAt.remove(charter.group());
                        signal(new modelMeshSignal(signal.charter(), null, from, modelMeshSignal.BYE, bye("left")));
                        return;
                    }
                    // an invitation this device lost (it restarted before answering): a member's knock shows it again
                    if (charter.members().contains(me) && charter.members().contains(from)
                            && !refusedGroups.contains(charter.group()) && acceptInvitations
                            && invitations.putIfAbsent(charter.group(), signal.charter()) == null) {
                        invitedAt.putIfAbsent(charter.group(), clock.getAsLong());
                        listener.onInvite(charter);
                    }
                    return;
                }
                adopt(held, signal.charter(), charter);
                knocked(held, from, flag(body, "back"), flag(body, "direct"), relayFlag(body));
            }
            case modelMeshSignal.OFFER -> {
                if (held == null) {
                    warn("offre de " + shortId(from) + " ignorée : groupe non tenu ici");
                    return;
                }
                adopt(held, signal.charter(), charter);
                offered(held, from, text(body, "id"), text(body, "sdp"), flag(body, "direct"), relayFlag(body));
            }
            case modelMeshSignal.ANSWER -> {
                if (held == null) return;
                final link current = held.links.get(from);
                final String sdp = text(body, "sdp");
                if (current != null && current.offerer && !current.answered && current.rtc != null && sdp != null
                        && current.id.equals(text(body, "id"))) {
                    current.answered = true;
                    current.rtc.accept(PATH_DIRECT.equals(current.path) ? withoutRelay(sdp) : sdp);
                } else {
                    warn("réponse de " + shortId(from) + " ignorée : " + (current == null ? "aucun lien en cours"
                            : !current.offerer ? "ce n'est pas nous qui offrons" : current.answered ? "déjà répondu"
                            : "id ou sdp différent"));
                }
            }
            case modelMeshSignal.BYE -> {
                final String why = text(body, "why");
                if (held == null) {
                    // the creator cancelled the invitation, or closed the group before an answer (2026-12-07)
                    if (from.equals(charter.creator()) && invitations.remove(charter.group()) != null) {
                        invitedAt.remove(charter.group());
                        log("invitation à " + charter.group() + " retirée par son créateur (" + why + ")");
                        listener.onGone(charter.group(), "cancelled");
                    }
                    return;
                }
                close(held, from);
                final boolean out = "removed".equals(why) || "cancelled".equals(why);
                if (from.equals(held.charter.creator()) && (out || "closed".equals(why))) {
                    // an invitation cancelled while this device had just accepted: it is taken out all the same
                    gone(held, out ? "removed" : why);
                } else if ("left".equals(why) && me.equals(held.charter.creator())) {
                    remove(held.charter.group(), from);
                }
            }
            case modelMeshSignal.ABSENT -> {
                // the member is not on the stream: a link waiting for it goes
                log(shortId(from) + " absent du flux de HiF (signal " + signal.body() + ")");
                if (held != null) {
                    final link waiting = held.links.get(from);
                    if (waiting != null && !waiting.open) close(held, from);
                }
            }
            case modelMeshSignal.REFUSED -> refused(held, charter, from, signal.body());
            default -> {
                // a kind this version does not know
            }
        }
    }

    private void refused(@Nullable group held, modelMeshCharter charter, String member, @Nullable String body) {
        final String reason = body == null ? "" : body.substring(body.indexOf(':') + 1);
        warn("HiF refuse le signal vers " + shortId(member) + " : " + body);
        if (held == null) {
            listener.onProblem(charter.group(), member, reason);
            return;
        }
        final link waiting = held.links.get(member);
        if (waiting != null && !waiting.open) close(held, member);
        if ("revoked".equals(reason) || "deleted".equals(reason)) {
            // the creator deleted the group, or lost the right (owner, 2026-11-15): it is deleted everywhere. The
            // members linked now are told; each one asks HiF before deleting, so no member can delete another's copy
            final JsonObject notice = new JsonObject();
            notice.addProperty("t", "revoked");
            final String text = notice.toString();
            for (link current : held.links.values()) {
                if (current.open && current.rtc != null) current.rtc.send(text);
            }
            gone(held, reason);
        } else if ("stale".equals(reason)) {
            gone(held, "stale");
        } else if ("device".equals(reason) && me.equals(held.charter.creator())) {
            // this device's certificate ended: renewed, and the charter signed again
            certificate = null;
            if (ensureCertificate() == null) listener.onProblem(charter.group(), member, "retry");
        } else {
            listener.onProblem(charter.group(), member, reason);
        }
    }

    // ================================================================== linking

    private void knockAll(group held) {
        for (String member : held.charter.members()) {
            final link current = held.links.get(member);
            if (!member.equals(me) && (current == null || !current.open)) knock(held, member, false);
        }
    }

    private void knock(group held, String member, boolean back) {
        final JsonObject body = new JsonObject();
        body.addProperty("back", back);
        body.addProperty("direct", allowDirect);
        body.addProperty("relay", acceptsRelay());
        // whether the member is known to be in (T7 1.29.0): a member that does not hold the group any more left it
        body.addProperty("in", in(held).contains(member));
        signal(new modelMeshSignal(held.compact, null, member, modelMeshSignal.KNOCK, body.toString()));
    }

    private void knocked(group held, String from, boolean back, boolean direct, boolean relay) {
        if (from.equals(me) || !held.charter.members().contains(from)) {
            warn("frappe de " + shortId(from) + " ignorée : pas membre de " + held.charter.group());
            return;
        }
        log("frappe de " + shortId(from) + (back ? " (retour)" : "") + " : "
                + (me.compareTo(from) < 0 ? "nous offrons" : back ? "il offrira" : "on frappe en retour, il offrira"));
        link current = held.links.get(from);
        if (!back && current != null) {
            // the member arrives again (it restarted): the old link is worth nothing
            close(held, from);
            current = null;
        }
        if (me.compareTo(from) < 0) {
            if (current == null) offer(held, from, direct, relay);
        } else if (!back) {
            knock(held, from, true);
        }
    }

    private void offer(group held, String peer, boolean peerDirect, boolean peerRelay) {
        final String path = path(allowDirect, acceptsRelay(), peerDirect, peerRelay);
        if (path == null) {
            warn("pas de lien avec " + shortId(peer) + " : " + (peerDirect ? "il n'accepte que le direct, ici le relais seul"
                    : "il n'accepte que le relais, ici le direct sans relais"));
            listener.onProblem(held.charter.group(), peer, noPath(allowDirect, peerDirect));
            return;
        }
        final boolean direct = !PATH_RELAY.equals(path);
        final iceServers servers = PATH_DIRECT.equals(path) ? stunOnly(ice()) : ice();
        if (servers == null && PATH_RELAY.equals(path)) {
            warn("pas de lien avec " + shortId(peer) + " : relais indisponible et lien direct non permis");
            listener.onProblem(held.charter.group(), peer, "relay");
            return;
        }
        final link created = new link(peer, newId(), true);
        created.path = path;
        held.links.put(peer, created);
        created.rtc = engine.create(servers, !direct, events(held, created));
        log("offre en préparation vers " + shortId(peer) + " (" + said(path) + ")");
        final String groupId = held.charter.group();
        created.rtc.offer(sdp -> events.execute(() -> {
            synchronized (meshNetwork.this) {
                final group now = groups.get(groupId);
                if (now == null || now.links.get(peer) != created) return;
                final JsonObject body = new JsonObject();
                body.addProperty("id", created.id);
                body.addProperty("sdp", sdp);
                body.addProperty("direct", direct);
                body.addProperty("relay", acceptsRelay());
                signal(new modelMeshSignal(now.compact, null, peer, modelMeshSignal.OFFER, body.toString()));
            }
        }), failure -> failed(groupId, created));
    }

    private void offered(group held, String from, @Nullable String id, @Nullable String sdp, boolean direct,
                         boolean relay) {
        // the member that sorts first offers: an offer the other way round is not followed
        if (id == null || sdp == null || from.compareTo(me) >= 0 || !held.charter.members().contains(from)) {
            warn("offre de " + shortId(from) + " ignorée : " + (id == null || sdp == null ? "id ou sdp absent"
                    : from.compareTo(me) >= 0 ? "c'est nous qui offrons" : "pas membre"));
            return;
        }
        close(held, from);
        final String path = path(allowDirect, acceptsRelay(), direct, relay);
        if (path == null) {
            warn("pas de réponse à " + shortId(from) + " : " + (direct ? "il n'accepte que le direct, ici le relais seul"
                    : "il n'accepte que le relais, ici le direct sans relais"));
            listener.onProblem(held.charter.group(), from, noPath(allowDirect, direct));
            return;
        }
        final boolean both = !PATH_RELAY.equals(path);
        final iceServers servers = PATH_DIRECT.equals(path) ? stunOnly(ice()) : ice();
        if (servers == null && PATH_RELAY.equals(path)) {
            warn("pas de réponse à " + shortId(from) + " : relais indisponible et lien direct non permis");
            listener.onProblem(held.charter.group(), from, "relay");
            return;
        }
        final link created = new link(from, id, false);
        created.path = path;
        held.links.put(from, created);
        created.rtc = engine.create(servers, !both, events(held, created));
        log("réponse en préparation pour " + shortId(from) + " (" + said(path) + ")");
        final String groupId = held.charter.group();
        created.rtc.answer(PATH_DIRECT.equals(path) ? withoutRelay(sdp) : sdp, answer -> events.execute(() -> {
            synchronized (meshNetwork.this) {
                final group now = groups.get(groupId);
                if (now == null || now.links.get(from) != created) return;
                final JsonObject body = new JsonObject();
                body.addProperty("id", id);
                body.addProperty("sdp", answer);
                signal(new modelMeshSignal(now.compact, null, from, modelMeshSignal.ANSWER, body.toString()));
            }
        }), failure -> failed(groupId, created));
    }

    private void failed(String groupId, link failed) {
        events.execute(() -> {
            synchronized (meshNetwork.this) {
                final group held = groups.get(groupId);
                if (held == null || held.links.get(failed.peer) != failed) return;
                warn("lien avec " + shortId(failed.peer) + " en échec : description WebRTC refusée");
                close(held, failed.peer);
                listener.onProblem(groupId, failed.peer, "link");
            }
        });
    }

    private rtcEngine.events events(group held, link owner) {
        final String groupId = held.charter.group();
        return new rtcEngine.events() {
            @Override
            public void onOpen() {
                events.execute(() -> {
                    synchronized (meshNetwork.this) {
                        final group now = groups.get(groupId);
                        if (now == null || now.links.get(owner.peer) != owner || owner.open) return;
                        owner.open = true;
                        log("lien ouvert avec " + shortId(owner.peer) + " dans " + groupId);
                        markJoined(groupId, owner.peer);
                        listener.onLink(groupId, owner.peer, true);
                        hello(now, owner);
                    }
                });
            }

            @Override
            public void onText(String text) {
                events.execute(() -> {
                    synchronized (meshNetwork.this) {
                        final group now = groups.get(groupId);
                        if (now != null && now.links.get(owner.peer) == owner && owner.open) data(now, owner, text);
                    }
                });
            }

            @Override
            public void onDrained() {
                events.execute(() -> {
                    synchronized (meshNetwork.this) {
                        final group now = groups.get(groupId);
                        if (now != null && now.links.get(owner.peer) == owner) drain(owner);
                    }
                });
            }

            @Override
            public void onClosed() {
                events.execute(() -> {
                    synchronized (meshNetwork.this) {
                        final group now = groups.get(groupId);
                        if (now != null && now.links.get(owner.peer) == owner) {
                            if (owner.open) {
                                log("lien fermé avec " + shortId(owner.peer));
                            } else {
                                warn("lien avec " + shortId(owner.peer)
                                        + " fermé avant de s'ouvrir (ICE en échec : relais ou réseau injoignable ?)");
                            }
                            now.links.remove(owner.peer);
                            if (owner.open) {
                                listener.onLink(groupId, owner.peer, false);
                            } else if (PATH_DIRECT.equals(owner.path)) {
                                // the direct asked could not be made, and the relay is not allowed (2026-12-08)
                                warn("direct impossible avec " + shortId(owner.peer) + " : relais non permis, pas de lien");
                                listener.onProblem(groupId, owner.peer, "direct");
                            } else {
                                // it said nothing before (2026-12-07): the member stayed « ○ » with no reason
                                listener.onProblem(groupId, owner.peer, "link");
                            }
                        }
                    }
                });
            }
        };
    }

    private void close(group held, String peer) {
        final link current = held.links.remove(peer);
        if (current == null) return;
        if (current.rtc != null) current.rtc.close();
        if (current.open) listener.onLink(held.charter.group(), peer, false);
    }

    // ================================================================== over a link

    private void hello(group held, link owner) {
        final JsonObject hello = new JsonObject();
        hello.addProperty("t", "hello");
        hello.addProperty("device", certificate);
        hello.addProperty("charter", held.compact);
        final JsonObject have = new JsonObject();
        if (modelMeshCharter.CATCH_UP.equals(held.charter.history())) {
            for (Map.Entry<String, Long> entry : store.held(held.charter.group()).entrySet()) {
                have.addProperty(entry.getKey(), entry.getValue());
            }
        }
        hello.add("have", have);
        if (owner.rtc != null) owner.rtc.send(hello.toString());
    }

    private void data(group held, link owner, String text) {
        final JsonObject data = json(text);
        final String type = text(data, "t");
        if (type == null) return;
        switch (type) {
            case "hello" -> {
                final String device = text(data, "device");
                final modelIdentityDevice checked = readCertificate(device, owner.peer);
                if (checked == null || checked.exp() < clock.getAsLong()) {
                    close(held, owner.peer);
                    listener.onProblem(held.charter.group(), owner.peer, "device");
                    return;
                }
                owner.peerCertificate = device;
                final String charter = text(data, "charter");
                final modelMeshCharter read = readCharter(charter);
                if (read != null) adopt(held, charter, read);
                if (groups.get(held.charter.group()) != held || held.links.get(owner.peer) != owner) return;
                if (modelMeshCharter.CATCH_UP.equals(held.charter.history())) catchUp(held, owner, data);
                wantMissing(held, owner);
            }
            case "want" -> giveMedia(held, owner, data);
            case "piece" -> takePiece(held, data);
            case "msg" -> {
                final String message = text(data, "doc");
                log("message reçu de " + shortId(owner.peer) + " par le lien");
                final String device = text(data, "device");
                if (message != null && device != null) take(held, owner, message, device);
            }
            case "charter" -> {
                final String charter = text(data, "charter");
                final modelMeshCharter read = readCharter(charter);
                if (read != null) adopt(held, charter, read);
            }
            // a member says HiF refused the group (deleted, revoked): HiF is asked through a harmless knock, and its
            // answer decides
            case "revoked" -> knock(held, owner.peer, true);
            default -> {
                // a kind this version does not know
            }
        }
    }

    /** Sends the member what it lacks, author by author. */
    private void catchUp(group held, link owner, JsonObject hello) {
        final JsonObject have = hello.has("have") && hello.get("have").isJsonObject()
                ? hello.getAsJsonObject("have") : new JsonObject();
        for (String author : store.held(held.charter.group()).keySet()) {
            long after = 0;
            try {
                if (have.has(author)) after = have.get(author).getAsLong();
            } catch (RuntimeException unreadable) {
                after = 0;
            }
            for (String[] kept : store.messagesAfter(held.charter.group(), author, after)) {
                if (owner.rtc == null || !owner.rtc.send(envelope(kept[0], kept[1]))) return;
            }
        }
    }

    /** A message from a link: kept and shown when it is new and its signature holds. */
    private void take(group held, @Nullable link from, String compact, String device) {
        final modelMeshMessage message;
        try {
            final meshDocument document = meshDocument.parse(compact).requireType(enumIdentityDocument.meshMessage);
            final modelMeshMessage read = document.content(modelMeshMessage.class);
            final modelIdentityDevice author = readCertificate(device, read.author());
            if (author == null || !document.signedBy(meshDocument.fromBase64url(author.key()))) return;
            message = read;
        } catch (meshDocument.refused | IllegalArgumentException unreadable) {
            return;
        }
        if (!held.charter.group().equals(message.group()) || message.seq() < 1 || message.author() == null) return;
        final boolean member = held.charter.members().contains(message.author());
        final String kind = message.kind();
        if (modelMeshMessage.TEXT.equals(kind)) {
            if (!member) return;
        } else if (modelMeshMessage.NAME.equals(kind)) {
            if (!message.author().equals(held.charter.creator())) return;
        } else if (JOIN.equals(kind)) {
            if (!member) return;
        } else if (VigilEdits.KIND.equals(kind)) {
            // an edit changes a text of its own author only, written before it
            if (!member || !VigilEdits.valid(message)) return;
        } else if (VigilMedia.KIND.equals(kind)) {
            if (!member || !VigilMedia.valid(message)) return;
        } else if (!modelMeshMessage.LEAVE.equals(kind)) {
            return;
        }
        if (!store.message(held.charter.group(), message.author(), message.seq(), compact, device)) return;
        if (JOIN.equals(kind)) {
            markJoined(held.charter.group(), message.author());
            listener.onCharter(held.charter);
            return;
        }
        if (modelMeshMessage.LEAVE.equals(kind)) {
            if (member && me.equals(held.charter.creator())) remove(held.charter.group(), message.author());
            return;
        }
        listener.onMessage(message);
        // the bytes of a media are asked from the member who passed the message on
        if (VigilMedia.KIND.equals(kind) && from != null) want(held, from, message.author(), message.seq());
    }

    // ================================================================== media

    private static String mediaKey(String group, String author, long seq) {
        return group + "\n" + author + "\n" + seq;
    }

    /** Asks a member for the bytes of a media this device lacks, unless asked of it a moment ago. */
    private void want(group held, link owner, String author, long seq) {
        if (owner.rtc == null || !owner.open) return;
        if (store.media(held.charter.group(), author, seq) != null) return;
        final long now = clock.getAsLong();
        final String key = mediaKey(held.charter.group(), author, seq) + "\n" + owner.peer;
        final Long asked = wantedAt.get(key);
        if (asked != null && now - asked < WANT_AGAIN_MS) return;
        if (wantedAt.size() > 1000) wantedAt.clear();
        wantedAt.put(key, now);
        final JsonObject want = new JsonObject();
        want.addProperty("t", "want");
        want.addProperty("a", author);
        want.addProperty("s", seq);
        owner.rtc.send(want.toString());
    }

    /** Asks a member who just linked for the latest media this device keeps the message of but not the bytes. */
    private void wantMissing(group held, link owner) {
        final List<modelMeshMessage> lacking = new ArrayList<>();
        for (String author : store.held(held.charter.group()).keySet()) {
            for (String[] kept : store.messagesAfter(held.charter.group(), author, 0)) {
                final modelMeshMessage message = readMessage(kept[0]);
                if (message == null || !VigilMedia.valid(message)) continue;
                if (store.media(held.charter.group(), author, message.seq()) == null) lacking.add(message);
            }
        }
        lacking.sort((a, b) -> Long.compare(b.iat(), a.iat()));
        for (int i = 0; i < Math.min(WANTS_AT_OPEN, lacking.size()); i++) {
            want(held, owner, lacking.get(i).author(), lacking.get(i).seq());
        }
    }

    /** A member asks for the bytes of a media: its pieces join the link's queue, sent as the link drains. */
    private void giveMedia(group held, link owner, JsonObject asked) {
        final String author = text(asked, "a");
        final long seq;
        try {
            seq = asked.get("s").getAsLong();
        } catch (RuntimeException unreadable) {
            return;
        }
        if (author == null) return;
        final byte[] bytes = store.media(held.charter.group(), author, seq);
        if (bytes == null) return;
        final int count = Math.max(1, (bytes.length + VigilMedia.PIECE - 1) / VigilMedia.PIECE);
        if (owner.outgoing.size() + count > OUTGOING_MAX) {
            warn("média n°" + seq + " de " + shortId(author) + " non envoyé à " + shortId(owner.peer)
                    + " : file pleine, il le redemandera");
            return;
        }
        for (int i = 0; i < count; i++) {
            final int from = i * VigilMedia.PIECE;
            final int to = Math.min(bytes.length, from + VigilMedia.PIECE);
            final JsonObject piece = new JsonObject();
            piece.addProperty("t", "piece");
            piece.addProperty("a", author);
            piece.addProperty("s", seq);
            piece.addProperty("i", i);
            piece.addProperty("n", count);
            piece.addProperty("d", java.util.Base64.getEncoder().encodeToString(java.util.Arrays.copyOfRange(bytes, from, to)));
            owner.outgoing.add(piece.toString());
        }
        drain(owner);
    }

    /** Sends the waiting pieces while the data channel is not full. */
    private void drain(link owner) {
        while (!owner.outgoing.isEmpty() && owner.open && owner.rtc != null
                && owner.rtc.buffered() < BUFFERED_MAX) {
            if (!owner.rtc.send(owner.outgoing.peek())) return;
            owner.outgoing.poll();
        }
    }

    /** A piece of a media: put together, checked against the signed digest once whole, then kept and shown. */
    private void takePiece(group held, JsonObject piece) {
        final String author = text(piece, "a");
        final long seq;
        final int index;
        final int count;
        final byte[] bytes;
        try {
            seq = piece.get("s").getAsLong();
            index = piece.get("i").getAsInt();
            count = piece.get("n").getAsInt();
            bytes = java.util.Base64.getDecoder().decode(text(piece, "d"));
        } catch (RuntimeException unreadable) {
            return;
        }
        if (author == null || seq < 1) return;
        final String groupId = held.charter.group();
        if (store.media(groupId, author, seq) != null) return;
        final long now = clock.getAsLong();
        assemblies.values().removeIf(stale -> now - stale.last > ASSEMBLY_MS);
        final String key = mediaKey(groupId, author, seq);
        assembly building = assemblies.get(key);
        if (building == null) {
            // only a media whose signed message this device keeps
            final List<String[]> kept = store.messagesAfter(groupId, author, seq - 1);
            final modelMeshMessage message = kept.isEmpty() ? null : readMessage(kept.get(0)[0]);
            if (message == null || message.seq() != seq || !VigilMedia.valid(message)) return;
            if (assemblies.size() >= ASSEMBLIES_MAX) return;
            building = new assembly(VigilMedia.read(message.body()), now);
            assemblies.put(key, building);
        }
        if (count != building.pieces.length || index < 0 || index >= count || bytes.length > VigilMedia.PIECE) return;
        building.last = now;
        if (building.pieces[index] == null) {
            building.pieces[index] = bytes;
            building.got++;
        }
        if (building.got < count) return;
        assemblies.remove(key);
        final java.io.ByteArrayOutputStream whole = new java.io.ByteArrayOutputStream(building.media.size());
        for (byte[] part : building.pieces) whole.write(part, 0, part.length);
        final byte[] media = whole.toByteArray();
        if (!VigilMedia.matches(building.media, media)) {
            warn("média n°" + seq + " de " + shortId(author) + " refusé : empreinte différente de celle signée");
            return;
        }
        store.media(groupId, author, seq, media);
        log("média n°" + seq + " de " + shortId(author) + " reçu (" + media.length + " octets)");
        listener.onMedia(groupId, author, seq);
    }

    private static @Nullable modelMeshMessage readMessage(String compact) {
        try {
            return meshDocument.parse(compact).requireType(enumIdentityDocument.meshMessage).content(modelMeshMessage.class);
        } catch (meshDocument.refused | IllegalArgumentException unreadable) {
            return null;
        }
    }

    private modelMeshMessage publish(group held, String kind, String body) {
        final long seq = store.held(held.charter.group()).getOrDefault(me, 0L) + 1;
        final modelMeshMessage message = new modelMeshMessage(held.charter.group(), me, seq, kind, body,
                clock.getAsLong());
        final String compact = meshDocument.sign(enumIdentityDocument.meshMessage, device, message).compact();
        store.message(held.charter.group(), me, seq, compact, certificate);
        final String envelope = envelope(compact, certificate);
        int sent = 0;
        for (link current : held.links.values()) {
            if (current.open && current.rtc != null && current.rtc.send(envelope)) sent++;
        }
        log(kind + " n°" + seq + " gardé et envoyé à " + sent + " membre(s) lié(s) sur "
                + (held.charter.members().size() - 1));
        return message;
    }

    private static String envelope(String message, String certificate) {
        final JsonObject envelope = new JsonObject();
        envelope.addProperty("t", "msg");
        envelope.addProperty("doc", message);
        envelope.addProperty("device", certificate);
        return envelope.toString();
    }

    // ================================================================== charters

    /** A higher revision of a held group, checked: kept, shown, and passed to the links. */
    private void adopt(group held, @Nullable String compact, modelMeshCharter charter) {
        if (compact == null || !held.charter.group().equals(charter.group())
                || !held.charter.creator().equals(charter.creator()) || charter.rev() <= held.charter.rev()) {
            return;
        }
        held.compact = compact;
        held.charter = charter;
        store.charter(charter.group(), compact);
        if (!charter.members().contains(me)) {
            gone(held, "removed");
            return;
        }
        for (String peer : new ArrayList<>(held.links.keySet())) {
            if (!charter.members().contains(peer)) close(held, peer);
        }
        listener.onCharter(charter);
        pushCharter(held);
    }

    /** The creator writes a new revision with these members. */
    private void revise(group held, List<String> members) {
        final modelMeshCharter next = new modelMeshCharter(held.charter.group(), me, held.charter.rev() + 1,
                List.copyOf(members), held.charter.history(), held.charter.receipt(), certificate, clock.getAsLong(),
                held.charter.level());
        held.compact = sign(next);
        held.charter = next;
        store.charter(next.group(), held.compact);
        listener.onCharter(next);
        pushCharter(held);
    }

    private void pushCharter(group held) {
        final JsonObject push = new JsonObject();
        push.addProperty("t", "charter");
        push.addProperty("charter", held.compact);
        final String text = push.toString();
        for (link current : held.links.values()) {
            if (current.open && current.rtc != null) current.rtc.send(text);
        }
    }

    private void gone(group held, String why) {
        forget(held);
        listener.onGone(held.charter.group(), why);
    }

    private void forget(group held) {
        for (String peer : new ArrayList<>(held.links.keySet())) close(held, peer);
        pendingSince.remove(held.charter.group());
        joined.remove(held.charter.group());
        groups.remove(held.charter.group());
        store.forget(held.charter.group());
    }

    private String sign(modelMeshCharter charter) {
        return meshDocument.sign(enumIdentityDocument.meshCharter, device, charter).compact();
    }

    // ================================================================== checking documents

    /**
     * A charter whose signatures hold: the creator's device certificate signed by HiF, the charter by that device,
     * the receipt by HiF, for the same group and creator. Whether the receipt is the creator's last, only HiF knows:
     * it checks it at each signal.
     */
    private @Nullable modelMeshCharter readCharter(@Nullable String compact) {
        try {
            final meshDocument document = meshDocument.parse(compact).requireType(enumIdentityDocument.meshCharter);
            final modelMeshCharter charter = document.content(modelMeshCharter.class);
            if (charter.group() == null || charter.creator() == null || charter.members() == null
                    || charter.members().contains(null) || charter.rev() < 1) {
                return null;
            }
            final modelIdentityDevice device = readCertificate(charter.device(), charter.creator());
            if (device == null || !document.signedBy(meshDocument.fromBase64url(device.key()))) return null;
            final meshDocument receiptDocument = meshDocument.parse(charter.receipt())
                    .requireType(enumIdentityDocument.meshReceipt);
            if (!receiptDocument.signedBy(serverKey(receiptDocument.kid()))) return null;
            final modelMeshReceipt receipt = receiptDocument.content(modelMeshReceipt.class);
            if (!charter.group().equals(receipt.group()) || !charter.creator().equals(receipt.creator())) return null;
            return charter;
        } catch (meshDocument.refused | IllegalArgumentException unreadable) {
            return null;
        }
    }

    /** A device certificate signed by HiF for this account (its end is checked where it matters). */
    private @Nullable modelIdentityDevice readCertificate(@Nullable String compact, @Nullable String account) {
        try {
            final meshDocument document = meshDocument.parse(compact).requireType(enumIdentityDocument.device);
            if (!document.signedBy(serverKey(document.kid()))) return null;
            final modelIdentityDevice device = document.content(modelIdentityDevice.class);
            return account != null && account.equals(device.sub()) && device.key() != null ? device : null;
        } catch (meshDocument.refused unreadable) {
            return null;
        }
    }

    /** A public key of HiF; an unknown kid makes T7 ask HiF again, at most every ten minutes. */
    private byte @Nullable [] serverKey(String kid) {
        byte[] key = serverKeys.get(kid);
        if (key != null) return key;
        final long now = clock.getAsLong();
        if (now - keysAskedAt < KEYS_MILLIS) return null;
        keysAskedAt = now;
        final result<Map<String, String>> asked = hif.keys();
        if (!asked.successful() || asked.value() == null) return null;
        for (Map.Entry<String, String> entry : asked.value().entrySet()) {
            try {
                serverKeys.put(entry.getKey(), meshDocument.fromBase64url(entry.getValue()));
            } catch (IllegalArgumentException ignored) {
                // a key that cannot be read is not kept
            }
        }
        final Map<String, String> kept = new LinkedHashMap<>();
        for (Map.Entry<String, byte[]> entry : serverKeys.entrySet()) {
            kept.put(entry.getKey(), meshDocument.base64url(entry.getValue()));
        }
        store.serverKeys(kept);
        return serverKeys.get(kid);
    }

    // ================================================================== the device key

    /**
     * A device key and a certificate valid for three days more at least; a new certificate makes the creator sign its
     * charters again.
     *
     * @return null, or why there is none
     */
    private @Nullable String ensureCertificate() {
        if (device == null) {
            device = meshDocument.key.generate();
            store.deviceSeed(device.seed());
            certificate = null;
        }
        final modelIdentityDevice current = certificate == null ? null : readCertificate(certificate, me);
        if (current != null && device.publicKeyText().equals(current.key())
                && current.exp() - clock.getAsLong() > RENEW_BEFORE) {
            return null;
        }
        final result<String> issued = hif.certify(nameT8, device.publicKeyText());
        if (!issued.successful() || issued.value() == null || readCertificate(issued.value(), me) == null) {
            return issued.successful() ? "device" : issued.reason();
        }
        certificate = issued.value();
        store.certificate(certificate);
        for (group held : groups.values()) {
            if (me.equals(held.charter.creator())) revise(held, held.charter.members());
        }
        return null;
    }

    // ================================================================== small things

    /** STUN and the relay, asked again before they end; null when HiF's relay is off. */
    private @Nullable iceServers ice() {
        final long now = clock.getAsLong();
        if (ice != null && ice.expiresAt() - now > 5 * 60_000L) return ice;
        if (now < iceOffUntil) return null;
        final result<iceServers> asked = hif.ice();
        if (asked.successful() && asked.value() != null) {
            ice = asked.value();
            iceAskedAt = now;
            // the addresses only: the credentials never go to a journal
            log("relais donné par HiF : " + ice.urls());
            return ice;
        }
        if ("off".equals(asked.reason())) iceOffUntil = now + ICE_OFF_MILLIS;
        warn("relais refusé par HiF : " + asked.reason());
        return null;
    }

    // ================================================================== the relay test

    /**
     * Tests HiF's relay from this device before creating or joining a group, and tells HiF what was found (owner,
     * 2026-12-07: HiF must not offer a flow it cannot carry; on hif-alpha the relay listened but a box kept it shut).
     * HiF judges the relay unreachable when several accounts fail, and then refuses for everyone (HiF RelayHealth).
     *
     * @return {@code relay} when this device could not reach it; {@code null} when it did, when the relay is off (the
     *         direct rules decide, as before) or when the engine cannot tell
     */
    private @Nullable String relayCheck() {
        final long started = clock.getAsLong();
        iceServers servers;
        synchronized (this) {
            servers = ice();
        }
        if (servers == null) return null;
        Boolean reachable;
        try {
            reachable = probe(servers);
            if (Boolean.FALSE.equals(reachable)) {
                // credentials kept from before: HiF may have restarted with a new secret since; asked again, once
                final boolean kept;
                synchronized (this) {
                    kept = iceAskedAt < started;
                    if (kept) {
                        ice = null;
                        servers = ice();
                    }
                }
                if (kept && servers != null) {
                    log("test du relais : échec avec des identifiants gardés (HiF redémarré ?), nouvel essai avec "
                            + "des identifiants neufs");
                    reachable = probe(servers);
                }
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return null;
        } catch (java.util.concurrent.ExecutionException | RuntimeException failed) {
            warn("test du relais impossible : " + failed);
            return null;
        }
        if (reachable == null) {
            log("test du relais : ce moteur WebRTC ne sait pas le faire");
            return null;
        }
        final result<Boolean> told = hif.relay(reachable);
        if (reachable) {
            log("test du relais : atteint" + (told.successful() ? ", HiF prévenu" : ", HiF non prévenu (" + told.reason() + ")"));
            return null;
        }
        warn("test du relais : INJOIGNABLE depuis cet appareil" + (told.successful() ? ", HiF prévenu"
                + (Boolean.TRUE.equals(told.value()) ? " (il le juge injoignable pour tous)" : "")
                : ", HiF non prévenu (" + told.reason() + ")"));
        return "relay";
    }

    /** One relay test by the engine: true, false (none within {@link #PROBE_SECONDS}), or null when it cannot tell. */
    private @Nullable Boolean probe(iceServers servers)
            throws InterruptedException, java.util.concurrent.ExecutionException {
        final java.util.concurrent.CompletableFuture<Boolean> found = new java.util.concurrent.CompletableFuture<>();
        engine.probe(servers, found::complete);
        try {
            return found.get(PROBE_SECONDS, java.util.concurrent.TimeUnit.SECONDS);
        } catch (java.util.concurrent.TimeoutException late) {
            return Boolean.FALSE;
        }
    }

    // ================================================================== journal

    /** Sends a signal over the stream and says so; false when the stream is not open. */
    private boolean signal(modelMeshSignal signal) {
        final boolean sent = hif.signal(signal);
        if (sent) {
            log("envoyé " + signal.kind() + " à " + shortId(signal.to()));
        } else {
            warn("non envoyé " + signal.kind() + " à " + shortId(signal.to()) + " : flux fermé ou sans clé mesh");
        }
        return sent;
    }

    private void log(String message) {
        Journals.info(journal, TAG, message);
    }

    private void warn(String message) {
        Journals.warn(journal, TAG, message, null);
    }

    /** The start of an account id: enough to tell the members apart in a journal. */
    static String shortId(@Nullable String id) {
        if (id == null) return "?";
        return id.length() <= 10 ? id : id.substring(0, 10) + "…";
    }

    private String newId() {
        final byte[] bytes = new byte[9];
        random.nextBytes(bytes);
        return meshDocument.base64url(bytes);
    }

    private static String bye(String why) {
        final JsonObject body = new JsonObject();
        body.addProperty("why", why);
        return body.toString();
    }

    private static JsonObject json(@Nullable String text) {
        if (text == null || text.isEmpty()) return new JsonObject();
        try {
            final var parsed = JsonParser.parseString(text);
            return parsed.isJsonObject() ? parsed.getAsJsonObject() : new JsonObject();
        } catch (RuntimeException unreadable) {
            return new JsonObject();
        }
    }

    private static @Nullable String text(JsonObject object, String name) {
        try {
            return object.has(name) && !object.get(name).isJsonNull() ? object.get(name).getAsString() : null;
        } catch (RuntimeException unreadable) {
            return null;
        }
    }

    /** The words of a path, in the journal. */
    private static String said(String path) {
        return switch (path) {
            case PATH_DIRECT -> "direct seul, jamais de relais";
            case PATH_RELAY -> "relais seul";
            default -> "direct permis, relais en secours";
        };
    }

    /** Does the member accept the relay? A member older than T7 1.32.0 says nothing, and always took it. */
    private static boolean relayFlag(JsonObject body) {
        return !body.has("relay") || flag(body, "relay");
    }

    private static boolean flag(JsonObject object, String name) {
        try {
            return object.has(name) && object.get(name).getAsBoolean();
        } catch (RuntimeException unreadable) {
            return false;
        }
    }
}
