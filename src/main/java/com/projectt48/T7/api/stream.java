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
import com.projectt48.T7.interfaces.sessionStorage;
import com.projectt48.T7.interfaces.streamListener;
import com.projectt48.T7.interfaces.wsConnection;
import com.projectt48.T7.part.encryption;
import com.projectt48.T7.part.transport;
import com.projectt48.T7.records.renewalOutcome;
import org.jspecify.annotations.Nullable;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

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
 */
public final class stream {

    /** L'en-tête qui porte le jeton de session pendant le handshake. */
    public static final String HEADER_TOKEN = "token";

    private final String wsBaseUrl;
    private final sessionStorage session;
    private final wsConnection network;
    private final Gson gson = new Gson();

    private volatile wsConnection.@Nullable session connection;

    /** Numéro de la dernière ouverture : une fermeture tardive de l'ancien flux ne touche pas le nouveau. */
    private int generation;

    /** Ce qui rouvre une session refusée ; {@code null} pour un flux bâti sans transport (tests). */
    private final @Nullable transport renewal;

    public stream(String wsBaseUrl, sessionStorage session, wsConnection network) {
        this(wsBaseUrl, session, network, null);
    }

    /**
     * @param renewal le transport du même client : c'est lui qui rouvre une session que le serveur a perdue, avant
     *                l'ouverture ou après un handshake refusé
     */
    public stream(String wsBaseUrl, sessionStorage session, wsConnection network, @Nullable transport renewal) {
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

        // un seul flux par instance : l'ancien est fermé plutôt qu'oublié ouvert
        close();

        final String url = wsBaseUrl + "ws/" + segment(idUser) + "/" + segment(deviceId) + "/" + segment(version);
        final Map<String, String> headers = new LinkedHashMap<>();
        headers.put(HEADER_TOKEN, token);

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
                    dispatch(encryptedMessage, listener);
                }

                @Override
                public void onClose(int code, String reason) {
                    release(mine);
                    final maintenance watched = maintenance;
                    if (watched != null) watched.streamClosed(code, reason);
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

    public boolean send(enumWs flag, @Nullable Object model, @Nullable String actionKey) {
        final wsConnection.session open = this.connection;
        if (open == null || !open.isOpen()) return false;

        final modelCompilNormalWsCall call = new modelCompilNormalWsCall();
        call.setFlag(flag);
        call.setModel(model != null ? gson.toJson(model) : null);
        call.setSpecialKey(actionKey);

        return open.send(encryption.encrypt(gson.toJson(call)));
    }

    /**
     * Ferme le flux. Le jeton de session reste valide : fermer un flux n'est pas se déconnecter.
     */
    public synchronized void close() {
        final wsConnection.session open = this.connection;
        if (open != null) {
            this.connection = null;
            open.close(1000, "close requested");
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
                    if (key != null) listener.onPrivateKey(key);
                    else listener.onUnknownEvent(header.getFlag(), header, payload);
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
                 notificationDeleteMessageWs, notificationDeleteGroupWs, alertWs -> true;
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
