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

    /**
     * Motif d'une réponse lue, mais sans les données attendues : le modèle demandé n'a pas pu en être tiré (champ
     * absent, forme d'une autre version du serveur).
     */
    public static final String REASON_UNREADABLE = "unreadable";

    /**
     * Refusal of HiF 2.0.0-beta-20: the thirteenth circle keeps the two accounts apart (a banished account only reads and
     * writes with the banished accounts and those that chose to see the thirteenth circle). Given for a vote, a report,
     * a group to join and a survey to answer.
     */
    public static final String REASON_CIRCLE13 = "circle13";

    /**
     * Refusal of HiF 2.0.0-beta-115 (Aegis, HiF DEFENSE.md): too many searches or group creations in a short time from
     * this account; the host says « try again in a moment ». A request between two accounts gives instead the outcome
     * {@code busy} with its {@code retryAt}. Since HiF 2.0.0-beta-119 also any call over the limit of every call of an
     * account (or of an address before a session): HTTP 429 whose body is {@code busy}.
     */
    public static final String REASON_BUSY = "busy";

    /**
     * Motif d'une réponse que le client n'a pas pu déchiffrer : bibliothèques de chiffrement ou de modèles
     * incompatibles entre le client et le serveur, ou réponse qui ne vient pas de HiF (page d'erreur d'un proxy).
     */
    public static final String REASON_UNDECRYPTABLE = "undecryptable";

    /**
     * Reason of a call that reached another server than the one meant: HiF answered 421, its public address is not the
     * one the host gave ({@code clientT7.origin()}; HiF APRES-TESTS.md §20).
     */
    public static final String REASON_WRONG_SERVER = "wrongServer";

    /** Motif d'une réponse déchiffrée qui n'a pas la forme de HiF ({@code T8_value} et son {@code StateRequest}). */
    public static final String REASON_MALFORMED = "malformed";
}
