package com.projectt48.T7.vigil;

/**
 * Where the account's ephemeral Vigil goes when a screen offers to create one on a server (owner, 2026-11-22: one for
 * the whole account, whatever server launches it; HiF T8-VERS-T7.md, phase 9). T8 {@code MeshHost.Place} before.
 */
public enum VigilPlace {
    /** It lives on that server already: open it there. */
    HERE,
    /** None is held: it now lives on that server. */
    MOVED,
    /** The account holds its one Vigil on another server: it is left or deleted there first. */
    ELSEWHERE
}
