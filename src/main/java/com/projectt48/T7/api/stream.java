/*
 *
 */
package com.projectt48.T7.api;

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
 * Le flux temps réel : une connexion WebSocket, chiffrée, typée.
 *
 * <h2>Ce que l'application n'a pas à savoir</h2>
 * Le serveur envoie un tableau de deux éléments — un entête {@code modelInfoWs} qui porte le
 * drapeau, et une charge sérialisée —, le tout chiffré. Dans l'autre sens, un
 * {@code modelCompilNormalWsCall} porte le drapeau, le modèle et la clé fonctionnelle qui autorise
 * l'envoi. Rien de cela ne remonte : l'application implémente {@link streamListener} et reçoit des
 * modèles.
 *
 * <h2>Ce qui autorise un envoi</h2>
 * Le serveur ne se fie pas au drapeau seul : chaque type d'envoi est gardé par une clé
 * fonctionnelle, reçue dans la clé privée de session à l'ouverture. C'est pourquoi {@link #send}
 * demande cette clé — la donner au hasard fait rejeter le message en silence côté serveur.
 *
 * <h2>The resume after a cut (HiF 2.0.0-beta-36, owner 2026-11-15)</h2>
 * The stream asks HiF for numbered frames (header {@value #HEADER_RESUME}). HiF then greets each connection with
 * {@code ~resume <stream> <resumed|fresh> <ack>} and numbers its frames ({@code ~<n> <frame>}); this side numbers its
 * own frames the same way, keeps them until HiF acknowledges them ({@code ~ack <n>}), and acknowledges HiF's from time
 * to time. When the connection drops, the next {@link #connect} names the stream and the last frame read: HiF sends
 * again what was missed, and this side sends again what HiF did not receive. The application is told by
 * {@link streamListener#onResume}: resumed, nothing was lost; fresh, it reads everything again as before. A HiF without
 * the resume answers without a greeting: the stream works as before, without numbers. Nothing of it reaches the
 * application otherwise.
 */
public final class stream {

    /** L'en-tête qui porte le jeton de session pendant le handshake. */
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

    /** Numéro de la dernière ouverture : une fermeture tardive de l'ancien flux ne touche pas le nouveau. */
    private volatile int generation;

    /** Ce qui rouvre une session refusée ; {@code null} pour un flux bâti sans transport (tests). */
    private final @Nullable transport renewal;

    stream(String wsBaseUrl, sessionStorage session, wsConnection network) {
        this(wsBaseUrl, session, network, null);
    }

    /**
     * @param renewal le transport du même client : c'est lui qui rouvre une session que le serveur a perdue, avant
     *                l'ouverture ou après un handshake refusé
     */
    stream(String wsBaseUrl, sessionStorage session, wsConnection network, @Nullable transport renewal) {
        this.wsBaseUrl = checkAddress(wsBaseUrl);
        this.session = session;
        this.network = network;
        this.renewal = renewal;
    }

    /**
     * Ouvre le flux pour un utilisateur.
     *
     * @param idUser   le compte, tel que le serveur l'a attribué
     * @param deviceId l'identifiant d'installation — le serveur ferme les autres connexions du même
     *                 appareil, un utilisateur n'ayant qu'un flux par installation
     * @param version  la version de l'application, transmise au serveur
     */
    public synchronized void connect(String idUser, String deviceId, String version, streamListener listener) {
        String token = session.sessionToken();
        if ((token == null || token.isBlank()) && renewal != null) {
            // une session perdue plus tôt (un appel a reçu 401 sans pouvoir la rouvrir) : on essaie maintenant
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

        // un seul flux par instance : l'ancien est fermé plutôt qu'oublié ouvert — as a reconnection, so that HiF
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
                    // une erreur de transport ferme la socket : le flux n'est plus ouvert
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
     * Vrai si le handshake a été refusé faute de session et que la session n'a pas pu être rouverte : la perte
     * est alors définitive. Une session rouverte (ou que le serveur n'a pas pu juger) rend faux : l'erreur suit
     * son cours, et la tentative suivante de l'hôte passera avec le jeton neuf.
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
     * Le motif de fermeture de HiF quand la session du flux n'est pas (ou plus) valable : HiF accepte toujours le
     * handshake, puis ferme aussitôt — 1000 pour un jeton inconnu à l'ouverture (après un redémarrage), 1008 quand
     * la session expire ou est révoquée en cours de route.
     */
    static final String REASON_OPEN_FAIL = "openFail";

    /**
     * Le code que T7 rend à l'hôte quand il a rouvert la session après une telle fermeture : 1013, « réessayer plus
     * tard ». Un hôte qui relance sur les fermetures passagères relance donc, avec le jeton neuf.
     */
    public static final int CLOSE_RETRY = 1013;
    /** Le motif qui accompagne {@link #CLOSE_RETRY} dans ce cas. */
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

    void origin(origin watched) {
        this.origin = watched;
    }

    void obsolete(obsolete watched) {
        this.obsolete = watched;
    }

    /** Oublie la connexion, si c'est encore celle de cette ouverture. */
    private synchronized void release(int owner) {
        if (generation == owner) connection = null;
    }

    /** Un élément de chemin : un identifiant ne doit pas pouvoir y ajouter de barre oblique. */
    private static String segment(String value) {
        return urlEncode(value).replace("+", "%20");
    }

    /**
     * Encodage URL en UTF-8. La forme {@code encode(String, String)}, et non {@code encode(String, Charset)} :
     * cette dernière est API 33 côté Android. UTF-8 est garanti sur toute plateforme, l'exception
     * vérifiée ne se produit donc pas.
     */
    private static String urlEncode(String value) {
        try {
            return URLEncoder.encode(value, StandardCharsets.UTF_8.name());
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * Envoie un message au serveur.
     *
     * @param flag      ce que le message demande
     * @param model     le modèle transporté, sérialisé par T7 ; {@code null} si le drapeau se suffit
     * @param actionKey la clé fonctionnelle qui autorise cet envoi, tirée de la clé privée de session
     * @return faux si le flux n'est pas ouvert
     */
    /**
     * Reçoit de nouveau, ou décline, un type d'alerte faible ; la demande est signée avec la clé de ce type. Le serveur
     * ignore la demande pour un type fort.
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
     * Ferme le flux. Le jeton de session reste valide : fermer un flux n'est pas se déconnecter. HiF ne garde rien
     * pour une reprise : l'ouverture suivante commence un flux neuf.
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
     * @return vrai si le flux est ouvert
     */
    public boolean isOpen() {
        final wsConnection.session open = this.connection;
        return open != null && open.isOpen();
    }

    // =====================================================================
    // Réception
    // =====================================================================

    /**
     * Déchiffre, lit l'entête, et remet à l'application le modèle qui correspond au drapeau.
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
     * La suite de {@link #dispatch} une fois le message déchiffré : séparée pour pouvoir être
     * éprouvée sans chiffrement.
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

        // un drapeau que ce T6 ne connaît pas : un événement plus récent que cette version, que le
        // flux ne doit pas confondre avec un message corrompu
        if (unknownFlag) {
            listener.onUnknownEvent(null, header, payload);
            return;
        }

        if (header == null || header.getFlag() == null) {
            listener.onError(new IllegalStateException("Message sans drapeau."));
            return;
        }

        // une charge absente donnerait un modèle null à l'application : on la lui remet comme événement brut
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
                // trois drapeaux pour un même événement : déconnexion demandée, chute de connexion,
                // ou retrait explicite d'un groupe
                case notificationDisconnectToGroups, normalExitWs, failureExitWs ->
                        listener.onUserRemoved(gson.fromJson(payload, modelRemovedUserForGroupWs.class));
                // seul message dont la charge voyage dans l'entête, et non à côté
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
            // une charge mal formée ne doit pas tuer le flux : on la signale et on continue d'écouter
            listener.onError(e);
        }
    }

    /** Les drapeaux dont le modèle voyage à côté de l'entête, et que l'application attend non nul. */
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

    /** Vrai si l'entête brut nomme un drapeau, que ce T6 le connaisse ou non. */
    private boolean namesAFlag(String headerJson) {
        final JsonElement parsed = JsonParser.parseString(headerJson);
        if (!parsed.isJsonObject()) return false;
        final JsonObject object = parsed.getAsJsonObject();
        final JsonElement flag = object.get("flag");
        return flag != null && flag.isJsonPrimitive() && !flag.getAsString().isBlank();
    }

    /**
     * Refuse une adresse en clair, pour la même raison que le transport HTTP : la charge chiffrée
     * transporte sa propre clé, c'est TLS qui la protège.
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
