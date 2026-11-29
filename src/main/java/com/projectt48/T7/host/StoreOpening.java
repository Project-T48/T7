package com.projectt48.T7.host;

/**
 * What the check of the stored format found ({@link Store#openFormat}, owner's choice M4 of 2026-11-26; HiF
 * T8-VERS-T7.md, phase 8).
 *
 * @param found   the number found, {@code 0} when there was none (or it could not be read)
 * @param current the number now written
 * @param erased  {@code true} when the content was erased: the host erases the account's other local data and asks
 *                the user to log in again
 */
public record StoreOpening(int found, int current, boolean erased) {
}
