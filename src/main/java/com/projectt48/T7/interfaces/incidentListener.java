package com.projectt48.T7.interfaces;

import org.jspecify.annotations.Nullable;

/**
 * Reçoit chaque appel au serveur qui n'a pas abouti pour une raison technique : réseau, code HTTP, réponse
 * indéchiffrable ou d'une forme inattendue. Le motif rendu à l'appelant ({@code result.reason()}) reste un code
 * court ; le détail (message de l'exception, code reçu) n'arrive qu'ici, pour le journal de l'hôte.
 *
 * <p>Les refus ordinaires du serveur (un email déjà pris, un paramètre manquant) ne sont pas des incidents et ne
 * passent pas par ici. A lost session is one, wherever it comes from (a 401 with HiF's reason and how the renewal went,
 * or a servlet answering {@code session}), and so is every refusal of T10-rest ({@code restAccounts.incidents}): HiF
 * JOURNAL-CONNEXION.md lists them.
 */
@FunctionalInterface
public interface incidentListener {

    /**
     * @param path   le point d'entrée appelé, {@code selectVersion} par exemple
     * @param reason le motif rendu à l'appelant ({@code network}, {@code http-502}, {@code undecryptable},
     *               {@code malformed})
     * @param detail ce qu'on sait de plus : le message de l'exception, sans donnée de l'utilisateur
     */
    void incident(String path, String reason, @Nullable String detail);
}
