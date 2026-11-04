/*
 *
 */
package com.projectt48.T7.api;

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

    public stream(String wsBaseUrl, sessionStorage session, wsConnection network) {
        this.wsBaseUrl = checkAddress(wsBaseUrl);
        this.session = session;
        this.network = network;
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
        final String token = session.sessionToken();
        if (token == null || token.isBlank()) {
            listener.onError(new IllegalStateException(
                    "Aucune session ouverte : le flux exige un jeton, obtenu par accounts().login()."));
            return;
        }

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
                    listener.onOpen();
                }

                @Override
                public void onMessage(String encryptedMessage) {
                    dispatch(encryptedMessage, listener);
                }

                @Override
                public void onClose(int code, String reason) {
                    release(mine);
                    listener.onClose(code, reason);
                }

                @Override
                public void onError(Throwable cause) {
                    // une erreur de transport ferme la socket : le flux n'est plus ouvert
                    release(mine);
                    listener.onError(cause);
                }
            });
        } catch (RuntimeException e) {
            listener.onError(e);
        }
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
                 notificationDeleteMessageWs, notificationDeleteGroupWs -> true;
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
