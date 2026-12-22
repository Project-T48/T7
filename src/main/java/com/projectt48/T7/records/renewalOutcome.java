/*
 *
 */
package com.projectt48.T7.records;

/**
 * What reopening a session refused by the server gave ({@code transport.renew}).
 */
public enum renewalOutcome {
    /** A session is open: reopened just now, or already by another call during the wait. */
    RENEWED,
    /** The server refuses the renewal token (unknown, expired, already used, revoked): it is erased. */
    REFUSED,
    /** The server could not answer (network down, failure): the renewal token is kept. */
    UNAVAILABLE,
    /** No renewal token: the host does not store them, or the server handed none over. */
    NONE
}
