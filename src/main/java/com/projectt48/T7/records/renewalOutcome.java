/*
 *
 */
package com.projectt48.T7.records;

/**
 * Ce qu'a donné la rouverture d'une session refusée par le serveur ({@code transport.renew}).
 */
public enum renewalOutcome {
    /** Une session est ouverte : rouverte à l'instant, ou déjà par un autre appel pendant l'attente. */
    RENEWED,
    /** Le serveur refuse le jeton de renouvellement (inconnu, périmé, déjà employé, révoqué) : il est effacé. */
    REFUSED,
    /** Le serveur n'a pas pu répondre (réseau coupé, panne) : le jeton de renouvellement est gardé. */
    UNAVAILABLE,
    /** Aucun jeton de renouvellement : l'hôte ne les range pas, ou le serveur n'en a pas remis. */
    NONE
}
