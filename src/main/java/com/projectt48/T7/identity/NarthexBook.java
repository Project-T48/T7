package com.projectt48.T7.identity;

import com.projectt48.T7.host.Journal;
import com.projectt48.T7.host.Store;
import com.projectt48.T7.internal.identity.NarthexLedger;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.function.Function;

/**
 * The Narthexes the account visited, with what the last visit read (owner, 2026-11-16: the section that shows the
 * instances gives the points the account holds on each). One entry per server, whatever way its address is written.
 * Kept in the host's store under {@link #STORE_KEY}; it blocks on the store.
 *
 * <p>T8 {@code identity.InstanceBook} before phase 2 of HiF T8-VERS-T7.md.
 */
public interface NarthexBook {

    /** The key of the list in the host's {@link Store} (JSON; account data, erased at logout); absent when empty. */
    String STORE_KEY = "narthexes";

    /** @param authority what identifies a server in an address (« hôte[:port] », or its canonical address) */
    static NarthexBook create(Store store, Journal journal, Function<String, @Nullable String> authority) {
        return new NarthexLedger(store, journal, authority);
    }

    /** The Narthexes visited, by address; a file entry without address is left out. */
    List<NarthexVisit> list();

    /** Keeps what a visit read, in place of the last visit to the same server. */
    void record(NarthexVisit visited);

    /** Forgets a server (nothing changes there: only this phone's list). */
    void remove(String server);
}
