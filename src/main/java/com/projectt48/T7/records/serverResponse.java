/*
 *
 */
package com.projectt48.T7.records;

import org.jspecify.annotations.Nullable;

/**
 * Ce que rend un appel au serveur, une fois l'enveloppe ouverte.
 *
 * <p>HiF répond toujours la même forme : un état, et éventuellement des données. L'état vaut 1
 * quand la requête a abouti, 0 sinon, avec un motif — {@code var} pour un paramètre manquant,
 * {@code connexion} pour une base injoignable, {@code deprecated} pour un point d'entrée retiré.
 * T7 rend cette forme telle quelle plutôt que de la traduire en exceptions : un échec métier n'est
 * pas un incident, et l'appelant doit pouvoir distinguer les deux.
 *
 * @param aboutie  vraie si le serveur a traité la requête
 * @param motif    le motif d'échec, {@code null} en cas de succès
 * @param donnees  la charge utile déchiffrée, telle que renvoyée par le serveur
 */
public record serverResponse(boolean successful, @Nullable String reason, @Nullable String data) {

    public static serverResponse success(@Nullable String data) {
        return new serverResponse(true, null, data);
    }

    public static serverResponse failure(String reason) {
        return new serverResponse(false, reason, null);
    }

    /** Motif d'un appel qui n'a pas atteint le serveur — réseau coupé, hôte injoignable. */
    public static final String REASON_NETWORK = "network";

    /** Motif d'une session absente ou expirée : le serveur a répondu 401. */
    public static final String REASON_SESSION = "session";

    /** Motif d'une réponse illisible : enveloppe corrompue, ou chiffrement incompatible. */
    public static final String REASON_UNREADABLE = "unreadable";
}
