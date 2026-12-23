/*
 *
 */
package com.projectt48.T7.api;

import com.projectt48.T7.internal.net.ContentsWatch;
import com.projectt48.T7.internal.net.ExclusionWatch;
import com.projectt48.T6.enums.enumAlertType;
import com.projectt48.T6.model.modelAlertSubscription;
import com.projectt48.T6.model.modelAlert;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.projectt48.T6.enums.enumWs;
import com.projectt48.T6.model.modelCompilNormalWsCall;
import com.projectt48.T6.model.modelDeletedWs;
import com.projectt48.T6.model.modelGroup;
import com.projectt48.T6.model.modelInfoWs;
import com.projectt48.T6.model.modelKeyPrivateUser;
import com.projectt48.T6.model.modelMessageWs;
import com.projectt48.T6.model.modelPrivateKeyWs;
import com.projectt48.T6.model.modelRegisteredGroupsWs;
import com.projectt48.T6.model.modelRemovedUserForGroupWs;
import com.projectt48.T6.model.modelReportedWsResponse;
import com.projectt48.T6.model.modelRequestGroupUserWs;
import com.projectt48.T6.model.modelUserUpdate;
import com.projectt48.T6.model.mesh.modelMeshSignal;
import com.projectt48.T7.interfaces.sessionStorage;
import com.projectt48.T7.interfaces.streamListener;
import com.projectt48.T7.internal.net.wsConnection;
import com.projectt48.T7.internal.net.encryption;
import com.projectt48.T7.part.meshNetwork;
import com.projectt48.T7.internal.net.transport;
import com.projectt48.T7.records.renewalOutcome;
import org.jspecify.annotations.Nullable;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.LongSupplier;

/**
 * The real-time stream: a WebSocket connection, encrypted, typed.
 *
 * <h2>What the application does not have to know</h2>
 * The server sends an array of two elements — a {@code modelInfoWs} header that carries the flag, and a serialised
 * payload —, all encrypted. In the other direction, a {@code modelCompilNormalWsCall} carries the flag, the model and
 * the functional key that authorises the sending. None of this surfaces: the application implements {@link
 * streamListener} and receives models.
 *
 * <h2>What authorises a sending</h2>
 * The server does not rely on the flag alone: each type of sending is guarded by a functional key, received in the
 * session's private key at opening. This is why {@link #send} asks for that key — giving it at random gets the
 * message silently rejected on the server side.
 *
 * <h2>The resume after a cut (HiF 2.0.0-beta-36, owner 2026-11-15)</h2>
 * The stream asks HiF for numbered frames (header {@value #HEADER_RESUME}). HiF then greets each connection with
 * {@code ~resume <stream> <resumed|fresh> <ack>} and numbers its frames ({@code ~<n> <frame>}); this side numbers its
 * own frames the same way, keeps them until HiF acknowledges them ({@code ~ack <n>}), and acknowledges HiF's from
 * time to time. When the connection drops, the next {@link #connect} names the stream and the last frame read: HiF
 * sends again what was missed, and this side sends again what HiF did not receive. The application is told by {@link
 * streamListener#onResume}: resumed, nothing was lost; fresh, it reads everything again as before. A HiF without the
 * resume answers without a greeting: the stream works as before, without numbers. Nothing of it reaches the
 * application otherwise.
 */
public final class stream {

    /** The header that carries the session token during the handshake. */
    public static final String HEADER_TOKEN = "token";
    /** The handshake header in which the stream asks for numbered frames, and names the stream it resumes. */
    public static final String HEADER_RESUME = "resume";
    /** The close code with which the stream leaves a connection to open another: HiF keeps the stream for it. */
    public static final int CLOSE_RECONNECT = 4000;
    static final String HELLO = "~resume";
    static final String ACK = "~ack";
    static final String RESUMED = "resumed";
    /** HiF's frames are acknowledged every so many, or at the first one after this delay. */
    static final int ACK_EVERY = 16;
    static final long ACK_AFTER_MILLIS = 5_000;
    /** The frames of this side kept until HiF acknowledges them, at most. */
    static final int PENDING_MAX = 128;
    static final long PENDING_MAX_CHARS = 512 * 1024;

    /** A frame of this side, kept until HiF says it received it. */
    private record outgoing(long seq, String text) {
    }

    private final Object resumeLock = new Object();
    /** The stream HiF named, kept from one connection to the next; {@code null} before the first greeting. */
    private @Nullable String resumeEpoch;
    /** The number of the last frame of HiF read in that stream. */
    private long lastRead;
    private long nextOut = 1;
    private final ArrayDeque<outgoing> pending = new ArrayDeque<>();
    private long pendingChars;
    private int unacked;
    private long lastAckAt;
    /** The connection (by its generation) HiF greeted: its frames carry numbers. */
    private int numberedGeneration = -1;
    private LongSupplier clock = System::currentTimeMillis;

    private final String wsBaseUrl;
    private final sessionStorage session;
    private final wsConnection network;
    private final Gson gson = new Gson();

    private volatile wsConnection.@Nullable session connection;

    /** The private keys HiF gave on the last opening: the serverless groups sign their signals with them. */
    private volatile @Nullable modelKeyPrivateUser privateKey;
    /** The serverless groups started on this client, which receive the signals ({@code meshSignalWs}). */
    private volatile @Nullable meshNetwork mesh;

    /** Number of the last opening: a late closing of the old stream does not touch the new one. */
    private volatile int generation;

    /** What reopens a refused session; {@code null} for a stream built without a transport (tests). */
    private final @Nullable transport renewal;

    stream(String wsBaseUrl, sessionStorage session, wsConnection network) {
        this(wsBaseUrl, session, network, null);
    }

    /**
     * @param renewal the transport of the same client: it is what reopens a session the server has lost, before the
     *         opening or after a refused handshake
     */
    stream(String wsBaseUrl, sessionStorage session, wsConnection network, @Nullable transport renewal) {
        this.wsBaseUrl = checkAddress(wsBaseUrl);
        this.session = session;
        this.network = network;
        this.renewal = renewal;
    }

    /**
     * Opens the stream for a user.
     *
     * @param idUser   the account, as the server assigned it
     * @param deviceId the installation identifier — the server closes the other connections of the same device, a
     *         user having only one stream per installation
     * @param version  the application's version, passed on to the server
     */
    public synchronized void connect(String idUser, String deviceId, String version, streamListener listener) {
        String token = session.sessionToken();
        if ((token == null || token.isBlank()) && renewal != null) {
            // a session lost earlier (a call received 401 without being able to reopen it): try now
            final renewalOutcome outcome = renewal.renew(null);
            if (outcome == renewalOutcome.REFUSED) {
                listener.onSessionLost();
                return;
            }
            if (outcome == renewalOutcome.UNAVAILABLE) {
                listener.onError(new IllegalStateException("Session à rouvrir : le serveur n'a pas répondu."));
                return;
            }
            token = session.sessionToken();
        }
        if (token == null || token.isBlank()) {
            listener.onError(new IllegalStateException(
                    "Aucune session ouverte : le flux exige un jeton, obtenu par accounts().login()."));
            return;
        }
        final String presented = token;

        // a single stream per instance: the old one is closed rather than forgotten open — as a reconnection, so that HiF
        // keeps the stream for the new one
        closeWith(CLOSE_RECONNECT, "reconnect");

        final String url = wsBaseUrl + "ws/" + segment(idUser) + "/" + segment(deviceId) + "/" + segment(version);
        final Map<String, String> headers = new LinkedHashMap<>();
        headers.put(HEADER_TOKEN, token);
        headers.put(HEADER_RESUME, resumeHeader());
        final origin meant = origin;
        if (meant != null && meant.expected() != null) headers.put(origin.HEADER, meant.expected());

        final int mine = ++generation;
        try {
            this.connection = network.open(url, headers, new wsConnection.listener() {

                @Override
                public void onOpen() {
                    final maintenance watched = maintenance;
                    if (watched != null) watched.streamOpened();
                    listener.onOpen();
                }

                @Override
                public void onMessage(String encryptedMessage) {
                    receive(mine, encryptedMessage, listener);
                }

                @Override
                public void onClose(int code, String reason) {
                    release(mine);
                    final maintenance watched = maintenance;
                    if (watched != null) watched.streamClosed(code, reason);
                    final obsolete versions = obsolete;
                    if (versions != null) versions.streamClosed(code, reason);
                    final ExclusionWatch excluded = exclusion;
                    if (excluded != null) excluded.streamClosed(code, reason);
                    final ContentsWatch sides = contents;
                    if (sides != null) sides.streamClosed(code, reason);
                    if (closedForSession(code, reason)) {
                        switch (renewAfterRefusal(presented)) {
                            case RENEWED, UNAVAILABLE -> listener.onClose(CLOSE_RETRY, REASON_RENEWED);
                            default -> listener.onSessionLost();
                        }
                        return;
                    }
                    listener.onClose(code, reason);
                }

                @Override
                public void onError(Throwable cause) {
                    // a transport error closes the socket: the stream is no longer open
                    release(mine);
                    final origin meantServer = origin;
                    if (meantServer != null && cause instanceof wsConnection.refused refused
                            && refused.status() == origin.HTTP_STATUS) meantServer.streamRefused();
                    if (sessionRefused(cause, presented)) {
                        listener.onSessionLost();
                        return;
                    }
                    listener.onError(cause);
                }
            });
        } catch (RuntimeException e) {
            listener.onError(e);
        }
    }

    /**
     * True if the handshake was refused for lack of a session and the session could not be reopened: the loss is then
     * definitive. A session reopened (or that the server could not judge) returns false: the error takes its course,
     * and the host's next attempt will go through with the new token.
     */
    private boolean sessionRefused(Throwable cause, String presented) {
        if (!(cause instanceof wsConnection.refused refused) || refused.status() != 401) return false;
        final renewalOutcome outcome = renewAfterRefusal(presented);
        return outcome == renewalOutcome.REFUSED || outcome == renewalOutcome.NONE;
    }

    private renewalOutcome renewAfterRefusal(String presented) {
        if (renewal == null) {
            session.sessionToken(null);
            return renewalOutcome.NONE;
        }
        return renewal.renew(presented);
    }

    /**
     * HiF's closing reason when the stream's session is not (or no longer) valid: HiF always accepts the handshake,
     * then closes at once — 1000 for a token unknown at opening (after a restart), 1008 when the session expires or
     * is revoked along the way.
     */
    static final String REASON_OPEN_FAIL = "openFail";

    /**
     * The code T7 returns to the host when it has reopened the session after such a closing: 1013, « try again later
     * ». A host that restarts on passing closings therefore restarts, with the new token.
     */
    public static final int CLOSE_RETRY = 1013;
    /** The reason that goes with {@link #CLOSE_RETRY} in this case. */
    public static final String REASON_RENEWED = "sessionRenewed";

    private static boolean closedForSession(int code, @Nullable String reason) {
        return (code == 1000 || code == 1008) && REASON_OPEN_FAIL.equals(reason);
    }

    /** Where the stream tells that HiF closed it for its maintenance; set once by the client. */
    private volatile @Nullable maintenance maintenance;

    void maintenance(maintenance watched) {
        this.maintenance = watched;
    }

    /** Where the stream tells that HiF closed it for a T8 too old; set once by the client. */
    private volatile @Nullable obsolete obsolete;
    private volatile @Nullable origin origin;

    /** Where the stream tells that HiF closed it for an excluded account; set once by the client. */
    private volatile @Nullable ExclusionWatch exclusion;

    void exclusion(ExclusionWatch watched) {
        this.exclusion = watched;
    }

    /** Where the stream tells that HiF closed it because the account changed sides; set once by the client. */
    private volatile @Nullable ContentsWatch contents;

    void contents(ContentsWatch watched) {
        this.contents = watched;
    }

    void origin(origin watched) {
        this.origin = watched;
    }

    void obsolete(obsolete watched) {
        this.obsolete = watched;
    }

    /** Forgets the connection, if it is still that of this opening. */
    private synchronized void release(int owner) {
        if (generation == owner) connection = null;
    }

    /** A path element: an identifier must not be able to add a slash to it. */
    private static String segment(String value) {
        return urlEncode(value).replace("+", "%20");
    }

    /**
     * URL encoding in UTF-8. The {@code encode(String, String)} form, and not {@code encode(String, Charset)}: the
     * latter is API 33 on the Android side. UTF-8 is guaranteed on every platform, so the checked exception does not
     * occur.
     */
    private static String urlEncode(String value) {
        try {
            return URLEncoder.encode(value, StandardCharsets.UTF_8.name());
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * Sends a message to the server.
     *
     * @param flag      what the message asks for
     * @param model     the model carried, serialised by T7; {@code null} if the flag is enough by itself
     * @param actionKey the functional key that authorises this sending, taken from the session's private key
     * @return false if the stream is not open
     */
    /**
     * Receives again, or declines, a type of weak alert; the request is signed with the key of that type. The server
     * ignores the request for a strong type.
     */
    public boolean alertSubscription(enumAlertType type, boolean receive, @Nullable modelKeyPrivateUser keys) {
        final String key = keys != null ? keys.alertKey(type) : null;
        if (type == null || key == null) return false;
        return send(enumWs.alertSubscriptionWs, new modelAlertSubscription(type, receive), key);
    }

    /** The private keys HiF gave on the last opening, or {@code null} before. */
    public @Nullable modelKeyPrivateUser privateKey() {
        return privateKey;
    }

    /** The serverless groups that receive the signals; {@code null} stops them. */
    void mesh(@Nullable meshNetwork network) {
        this.mesh = network;
    }

    public boolean send(enumWs flag, @Nullable Object model, @Nullable String actionKey) {
        final wsConnection.session open = this.connection;
        if (open == null || !open.isOpen()) return false;

        final modelCompilNormalWsCall call = new modelCompilNormalWsCall();
        call.setFlag(flag);
        call.setModel(model != null ? gson.toJson(model) : null);
        call.setSpecialKey(actionKey);

        final String encrypted = encryption.encrypt(gson.toJson(call));
        synchronized (resumeLock) {
            if (numberedGeneration != generation) return open.send(encrypted);
            // a numbered connection: the frame is kept until HiF acknowledges it, and sent again after a cut. Sent
            // under the lock, after what a greeting sends again: HiF receives the numbers in order
            final long seq = nextOut++;
            final String numbered = "~" + seq + " " + encrypted;
            keep(new outgoing(seq, numbered));
            acknowledgeIfDue(open, true);
            return open.send(numbered);
        }
    }

    /**
     * Closes the stream. The session token stays valid: closing a stream is not signing out. HiF keeps nothing for a
     * resume: the next opening starts a new stream.
     */
    public synchronized void close() {
        closeWith(1000, "close requested");
    }

    private synchronized void closeWith(int code, String reason) {
        final wsConnection.session open = this.connection;
        if (open != null) {
            this.connection = null;
            open.close(code, reason);
        }
    }

    // =====================================================================
    // The resume
    // =====================================================================

    /** What the handshake says: the stream to resume and the last frame read, or {@code new}. */
    String resumeHeader() {
        synchronized (resumeLock) {
            return resumeEpoch == null ? "new" : resumeEpoch + " " + lastRead;
        }
    }

    /** For the tests: the time the acknowledgements are measured with. */
    void clock(LongSupplier clock) {
        this.clock = clock;
    }

    /**
     * A text from HiF on the connection {@code owner}: a greeting, an acknowledgement, a numbered frame, or — on a
     * connection HiF did not greet — a frame as before.
     */
    void receive(int owner, String text, streamListener listener) {
        final boolean numbered;
        synchronized (resumeLock) {
            numbered = numberedGeneration == owner;
        }
        if (!numbered) {
            if (text.startsWith(HELLO + " ")) {
                greeted(owner, text, listener);
                return;
            }
            dispatch(text, listener);
            return;
        }
        if (text.startsWith(ACK + " ")) {
            acknowledged(number(text.substring(ACK.length() + 1).trim()));
            return;
        }
        final int space = text.indexOf(' ');
        final long seq = text.startsWith("~") && space > 1 ? number(text.substring(1, space)) : -1;
        if (seq <= 0) {
            listener.onError(new IllegalStateException("Trame numérotée illisible."));
            return;
        }
        final boolean gap;
        synchronized (resumeLock) {
            // a frame read already (HiF sent it again): nothing to do
            if (seq <= lastRead) return;
            gap = seq > lastRead + 1;
            lastRead = seq;
            unacked++;
        }
        // frames are missing, which the protocol does not allow: the application reads everything again
        if (gap) {
            listener.onResume(false);
            final meshNetwork network = mesh;
            if (network != null) network.online();
        }
        dispatch(text.substring(space + 1), listener);
        final wsConnection.session open = this.connection;
        if (open != null) {
            synchronized (resumeLock) {
                acknowledgeIfDue(open, false);
            }
        }
    }

    /**
     * The greeting of a numbered connection: HiF goes on with the stream (and the frames this side kept that HiF did
     * not receive are sent again), or starts a new one (what this side kept goes: HiF could not tell what it received).
     */
    private void greeted(int owner, String text, streamListener listener) {
        final String[] parts = text.split(" ");
        if (parts.length < 4) {
            listener.onError(new IllegalStateException("Salut de reprise illisible."));
            return;
        }
        final String epoch = parts[1];
        final long serverAck = number(parts[3]);
        final boolean resumed;
        final wsConnection.session open = this.connection;
        synchronized (resumeLock) {
            // the greeting of a connection already replaced says nothing of the stream in force
            if (owner != generation) return;
            resumed = RESUMED.equals(parts[2]) && epoch.equals(resumeEpoch);
            if (!resumed) {
                resumeEpoch = epoch;
                lastRead = 0;
                nextOut = 1;
                pending.clear();
                pendingChars = 0;
            } else {
                forgetUpTo(serverAck);
            }
            unacked = 0;
            lastAckAt = clock.getAsLong();
            numberedGeneration = owner;
            if (resumed && open != null) {
                for (outgoing kept : new ArrayList<>(pending)) open.send(kept.text());
            }
        }
        listener.onResume(resumed);
        final meshNetwork network = mesh;
        if (!resumed && network != null && privateKey != null) network.online();
    }

    private void acknowledged(long upTo) {
        if (upTo <= 0) return;
        synchronized (resumeLock) {
            forgetUpTo(upTo);
        }
    }

    private void forgetUpTo(long upTo) {
        while (!pending.isEmpty() && pending.peekFirst().seq() <= upTo) {
            pendingChars -= pending.removeFirst().text().length();
        }
    }

    private void keep(outgoing frame) {
        pending.addLast(frame);
        pendingChars += frame.text().length();
        // beyond the bounds the oldest goes: a cut that long loses it, as before
        while (pending.size() > PENDING_MAX || (pendingChars > PENDING_MAX_CHARS && pending.size() > 1)) {
            pendingChars -= pending.removeFirst().text().length();
        }
    }

    /** Acknowledges HiF's frames when enough of them came, or some came a while ago, or this side sends anyway. */
    private void acknowledgeIfDue(wsConnection.session open, boolean sending) {
        if (unacked == 0) return;
        final long now = clock.getAsLong();
        if (!sending && unacked < ACK_EVERY && now - lastAckAt < ACK_AFTER_MILLIS) return;
        unacked = 0;
        lastAckAt = now;
        open.send(ACK + " " + lastRead);
    }

    /** For the tests: the frames of this side waiting for HiF's acknowledgement. */
    List<Long> pendingNumbers() {
        synchronized (resumeLock) {
            final List<Long> numbers = new ArrayList<>();
            for (outgoing frame : pending) numbers.add(frame.seq());
            return numbers;
        }
    }

    private static long number(String text) {
        try {
            return Long.parseLong(text);
        } catch (NumberFormatException unreadable) {
            return -1;
        }
    }

    /**
     * @return true if the stream is open
     */
    public boolean isOpen() {
        final wsConnection.session open = this.connection;
        return open != null && open.isOpen();
    }

    // =====================================================================
    // Reception
    // =====================================================================

    /**
     * Decrypts, reads the header, and hands the application the model that matches the flag.
     */
    private void dispatch(String encryptedMessage, streamListener listener) {
        final String plain;
        try {
            plain = encryption.decrypt(encryptedMessage);
        } catch (Exception e) {
            listener.onError(e);
            return;
        }
        if (plain == null) {
            listener.onError(new IllegalStateException("Message illisible : déchiffrement impossible."));
            return;
        }
        dispatchDecrypted(plain, listener);
    }

    /**
     * What follows {@link #dispatch} once the message is decrypted: separated so that it can be tested without
     * encryption.
     */
    void dispatchDecrypted(String plain, streamListener listener) {
        final modelInfoWs header;
        final String payload;
        final boolean unknownFlag;
        try {
            final JsonArray array = JsonParser.parseString(plain).getAsJsonArray();
            if (array.isEmpty()) {
                listener.onError(new IllegalStateException("Message vide."));
                return;
            }
            final String headerJson = array.get(0).getAsString();
            header = gson.fromJson(headerJson, modelInfoWs.class);
            payload = array.size() > 1 ? array.get(1).getAsString() : null;
            unknownFlag = header != null && header.getFlag() == null && namesAFlag(headerJson);

        } catch (Exception e) {
            listener.onError(e);
            return;
        }

        // a flag this T6 does not know: an event more recent than this version, which the stream must not confuse
        // with a corrupt message
        if (unknownFlag) {
            listener.onUnknownEvent(null, header, payload);
            return;
        }

        if (header == null || header.getFlag() == null) {
            listener.onError(new IllegalStateException("Message sans drapeau."));
            return;
        }

        // a missing payload would give the application a null model: it is handed over as a raw event
        if (payload == null && needsPayload(header.getFlag())) {
            listener.onUnknownEvent(header.getFlag(), header, null);
            return;
        }

        try {
            switch (header.getFlag()) {
                case registeredPrivateKeyWs -> {
                    final modelPrivateKeyWs envelope = gson.fromJson(payload, modelPrivateKeyWs.class);
                    final modelKeyPrivateUser key = envelope != null ? envelope.getPrivateKey() : null;
                    if (key != null) {
                        privateKey = key;
                        listener.onPrivateKey(key);
                        // the stream is signed now: the serverless groups knock at their members
                        final meshNetwork network = mesh;
                        if (network != null) network.online();
                    } else {
                        listener.onUnknownEvent(header.getFlag(), header, payload);
                    }
                }
                case notificationMessageWs, notificationUpdateMessageWs, notificationPointMessageAddWs,
                     presCallMessageWs, removePresCallMessageWs ->
                        listener.onMessage(header.getFlag(), gson.fromJson(payload, modelMessageWs.class));
                case notificationNewGroupWs ->
                        listener.onNewGroup(gson.fromJson(payload, modelGroup.class));
                case registeredGroupsAndKeysWs ->
                        listener.onRegisteredGroups(gson.fromJson(payload, modelRegisteredGroupsWs.class));
                // three flags for one event: requested disconnection, dropped connection, or explicit withdrawal from
                // a group
                case notificationDisconnectToGroups, normalExitWs, failureExitWs ->
                        listener.onUserRemoved(gson.fromJson(payload, modelRemovedUserForGroupWs.class));
                // the only message whose payload travels in the header, and not beside it
                case registeredUserWs -> {
                    if (header.getUsersWs() != null) listener.onRegisteredUsers(header.getUsersWs());
                    else listener.onUnknownEvent(header.getFlag(), header, payload);
                }
                case notificationReportWs ->
                        listener.onReport(gson.fromJson(payload, modelReportedWsResponse.class));
                case notificationUpdateUser ->
                        listener.onUserUpdate(gson.fromJson(payload, modelUserUpdate.class));
                case notificationActionSpecialGroupWs ->
                        listener.onPrivateGroupAction(gson.fromJson(payload, modelRequestGroupUserWs.class));
                case notificationDeleteMessageWs, notificationDeleteGroupWs -> {
                    final modelDeletedWs deleted = gson.fromJson(payload, modelDeletedWs.class);
                    if (deleted == null || deleted.getIdGroup() == null) {
                        listener.onUnknownEvent(header.getFlag(), header, payload);
                    } else if (header.getFlag() == enumWs.notificationDeleteMessageWs) {
                        listener.onMessageDeleted(deleted);
                    } else {
                        listener.onGroupDeleted(deleted);
                    }
                }
                case alertWs -> {
                    final modelAlert alert = gson.fromJson(payload, modelAlert.class);
                    if (alert == null || alert.type() == null) listener.onUnknownEvent(header.getFlag(), header, payload);
                    else listener.onAlert(alert);
                }
                case meshSignalWs -> {
                    final modelMeshSignal signal = gson.fromJson(payload, modelMeshSignal.class);
                    final meshNetwork network = mesh;
                    if (signal != null && network != null) network.receive(signal);
                    else listener.onUnknownEvent(header.getFlag(), header, payload);
                }
                default -> listener.onUnknownEvent(header.getFlag(), header, payload);
            }
        } catch (Exception e) {
            // a malformed payload must not kill the stream: it is reported and listening goes on
            listener.onError(e);
        }
    }

    /** The flags whose model travels beside the header, and that the application expects not to be null. */
    private static boolean needsPayload(enumWs flag) {
        return switch (flag) {
            case notificationMessageWs, notificationUpdateMessageWs, notificationPointMessageAddWs,
                 presCallMessageWs, removePresCallMessageWs, notificationNewGroupWs,
                 registeredGroupsAndKeysWs, notificationDisconnectToGroups, normalExitWs, failureExitWs,
                 notificationReportWs, notificationUpdateUser, notificationActionSpecialGroupWs,
                 notificationDeleteMessageWs, notificationDeleteGroupWs, alertWs, meshSignalWs -> true;
            default -> false;
        };
    }

    /** True if the raw header names a flag, whether this T6 knows it or not. */
    private boolean namesAFlag(String headerJson) {
        final JsonElement parsed = JsonParser.parseString(headerJson);
        if (!parsed.isJsonObject()) return false;
        final JsonObject object = parsed.getAsJsonObject();
        final JsonElement flag = object.get("flag");
        return flag != null && flag.isJsonPrimitive() && !flag.getAsString().isBlank();
    }

    /**
     * Refuses an address in clear, for the same reason as the HTTP transport: the encrypted payload carries its own
     * key, TLS is what protects it.
     */
    private static String checkAddress(@Nullable String url) {
        if (url == null || url.isBlank()) {
            throw new IllegalArgumentException("Une adresse de serveur est requise.");
        }
        if (!url.startsWith("wss://")) {
            throw new IllegalArgumentException(
                    "Adresse refusée : T7 exige wss://. La charge chiffrée transporte sa propre clé, "
                            + "c'est TLS qui la protège — " + url);
        }
        return url.endsWith("/") ? url : url + "/";
    }
}
