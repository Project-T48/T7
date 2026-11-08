/*
 *
 */
package com.projectt48.T7.interfaces;

import org.jspecify.annotations.Nullable;

/**
 * Où l'hôte range les secrets de session.
 *
 * <p>C'est le premier des points où T7 refuse de décider à la place de son hôte : une application
 * Android écrira dans ses préférences chiffrées, une application web dans sa session serveur, un
 * test en mémoire. T7 ne connaît que ces quatre méthodes — c'est ce qui lui permet de ne dépendre
 * ni du SDK Android, ni d'un conteneur.
 *
 * <p>Deux secrets, deux durées de vie :
 * <ul>
 *   <li>le <strong>jeton de session</strong>, obtenu à la connexion et présenté à chaque appel ;
 *       il tombe avec la session ;</li>
 *   <li>le <strong>jeton d'appareil</strong>, qui survit aux connexions : c'est lui qui distingue
 *       un appareil déjà vu d'un inconnu, et évite une vérification supplémentaire à chaque
 *       retour.</li>
 * </ul>
 *
 * <p>Les implémentations doivent supporter d'être appelées depuis plusieurs threads : T7 écrit le
 * jeton depuis le thread qui a fait la connexion, et le lit depuis chaque appel.
 */
public interface sessionStorage {

    /**
     * @return le jeton de session, ou {@code null} si aucune session n'est ouverte
     */
    @Nullable
    String sessionToken();

    /**
     * Enregistre le jeton de session. {@code null} efface — c'est ce que fait une déconnexion.
     */
    void sessionToken(@Nullable String token);

    /**
     * @return le jeton d'appareil déjà obtenu, ou {@code null} si cet appareil est inconnu du serveur
     */
    @Nullable
    String deviceToken();

    /**
     * Enregistre le jeton d'appareil rendu par le serveur.
     */
    void deviceToken(@Nullable String token);

    /**
     * Le jeton de renouvellement : remis à la connexion, il rouvre une session que le serveur a perdue
     * (redémarrage) ou laissée expirer, sans redemander le mot de passe. Il change à chaque emploi et le
     * serveur le révoque à la déconnexion. C'est le plus durable des trois secrets : à ranger chiffré.
     *
     * <p>Par défaut, un hôte qui ne le range pas n'en a jamais : une session perdue le reste, comme avant.
     *
     * @return le jeton de renouvellement, ou {@code null}
     */
    default @Nullable String renewalToken() {
        return null;
    }

    /**
     * Enregistre le jeton de renouvellement ; {@code null} efface.
     */
    default void renewalToken(@Nullable String token) {
    }
}
