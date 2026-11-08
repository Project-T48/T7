/*
 *
 */
package com.projectt48.T7.interfaces;

import java.util.Map;

/**
 * Comment l'hôte ouvre une connexion WebSocket.
 *
 * <p>Même raison que pour {@link httpCall} : le WebSocket du JDK n'existe pas sur Android, et une
 * application a déjà le sien. T7 décrit l'ouverture, l'envoi et la fermeture ; l'hôte fournit la
 * mécanique.
 *
 * <p>T7 ne demande rien de plus que du texte : le chiffrement, l'enveloppe et le typage des
 * événements sont son travail, pas celui du transport.
 */
public interface wsConnection {

    /**
     * Ouvre une connexion.
     *
     * @param url     l'adresse complète, en {@code wss://}
     * @param entetes les en-têtes du handshake — c'est là que voyage le jeton de session
     * @param ecoute  ce que T7 veut savoir de la connexion
     * @return la connexion ouverte, pour envoyer et fermer
     */
    session open(String url, Map<String, String> headers, listener listener);

    /**
     * Une connexion ouverte.
     */
    interface session {

        /**
         * Envoie un message texte. Rend faux si la connexion n'est plus ouverte.
         */
        boolean send(String message);

        /**
         * Ferme la connexion proprement.
         */
        void close(int code, String reason);

        /**
         * @return vrai tant que la connexion accepte des messages
         */
        boolean isOpen();
    }

    /**
     * Ce que le transport rapporte à T7. Les messages arrivent chiffrés : T7 s'en occupe.
     *
     * <p>L'implémentation doit livrer un message <strong>complet</strong> : si le transport reçoit
     * un texte fragmenté, c'est à lui de le rassembler avant d'appeler {@link #surMessage}. Un
     * fragment déchiffré isolément ne donnerait rien.
     */
    /**
     * Ce que l'hôte passe à {@link listener#onError} quand le serveur a répondu au handshake par un code HTTP au
     * lieu d'ouvrir la connexion — OkHttp le donne dans la réponse de {@code onFailure}. Un 401 dit que la session
     * n'est plus connue du serveur (redémarré, expirée) : T7 la rouvre avec le jeton de renouvellement avant que
     * l'hôte ne retente. Un hôte qui ne le distingue pas passe l'erreur brute : la reconnexion se fera, mais
     * sans renouvellement, contre une session morte.
     */
    final class refused extends RuntimeException {
        private final int status;

        public refused(int status) {
            super("handshake refusé : HTTP " + status);
            this.status = status;
        }

        /** Le code HTTP de la réponse au handshake. */
        public int status() {
            return status;
        }
    }

    interface listener {

        void onOpen();

        void onMessage(String encryptedMessage);

        void onClose(int code, String reason);

        void onError(Throwable cause);
    }
}
