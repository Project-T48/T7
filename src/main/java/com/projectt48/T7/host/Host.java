package com.projectt48.T7.host;

/**
 * What the host gives T7 once, for the whole client state (HiF T8-VERS-T7.md, phase 0): where to keep things, the time,
 * and where to write the journal. The network comes from T7 itself (owner's choice M5).
 *
 * <p>A future client only draws and fills these three (owner's choice M2: T7 is the core of every client).
 */
public record Host(Store store, Clock clock, Journal journal) {

    /** A host with the real clock. */
    public static Host of(Store store, Journal journal) {
        return new Host(store, new SystemClock(journal), journal);
    }
}
