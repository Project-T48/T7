/*
 *
 */
package com.projectt48.T7.records;

/**
 * An entry accepted on a secondary (route {@code identityEnter}, IDENTITY.md §5.2). The session token is stored in
 * the storage of that secondary's client; there is no renewal token: the host comes back with a new ticket from its
 * master.
 *
 * @param idUser     the global identifier
 * @param version    the account version retained by the secondary
 * @param circle     the public card's circle, to which the secondary applies its rules
 * @param master     the address of the current master
 * @param online     the user was connected to the master when the card was signed
 * @param unverified emergency migration that no server trusted by the secondary has countersigned
 * @param photoWanted the photo the card announces is missing on that secondary: the host gives it ({@code
 *         identity.givePhoto}, HiF owner 2026-12-08); {@code false} from a HiF that does not say it
 */
public record identityEntry(String idUser, long version, String circle, String master, boolean online, boolean unverified,
                            boolean photoWanted) {

    /** An entry whose secondary asks no photo. */
    public identityEntry(String idUser, long version, String circle, String master, boolean online, boolean unverified) {
        this(idUser, version, circle, master, online, unverified, false);
    }
}
