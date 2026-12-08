/*
 *
 */
package com.projectt48.T7.records;

/**
 * Une entrée acceptée sur un secondaire (route {@code identityEnter}, IDENTITY.md §5.2). Le jeton de session est
 * rangé dans le stockage du client de ce secondaire ; il n'y a pas de jeton de renouvellement : l'hôte revient avec
 * un nouveau ticket de son maître.
 *
 * @param idUser     l'identifiant global
 * @param version    la version du compte retenue par le secondaire
 * @param circle     le cercle de la fiche publique, auquel le secondaire applique ses règles
 * @param master     l'adresse du maître actuel
 * @param online     l'utilisateur était connecté au maître quand la fiche a été signée
 * @param unverified migration d'urgence qu'aucun serveur de confiance du secondaire n'a contresignée
 * @param photoWanted the photo the card announces is missing on that secondary: the host gives it
 *                    ({@code identity.givePhoto}, HiF owner 2026-12-08); {@code false} from a HiF that does not say it
 */
public record identityEntry(String idUser, long version, String circle, String master, boolean online, boolean unverified,
                            boolean photoWanted) {

    /** An entry whose secondary asks no photo. */
    public identityEntry(String idUser, long version, String circle, String master, boolean online, boolean unverified) {
        this(idUser, version, circle, master, online, unverified, false);
    }
}
