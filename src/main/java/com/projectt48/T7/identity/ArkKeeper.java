package com.projectt48.T7.identity;

import com.projectt48.T7.host.Journal;
import com.projectt48.T7.host.Store;
import com.projectt48.T7.internal.identity.ArkVault;
import org.jspecify.annotations.Nullable;

/**
 * Where the phone keeps its {@link Ark}, in the host's store under {@link #STORE_KEY}.
 *
 * <p>T8 {@code fonctionUserPreferences.getIdentityKept/setIdentityKept} before phase 2 of HiF T8-VERS-T7.md.
 */
public interface ArkKeeper {

    /** The key of the Ark in the host's {@link Store} (JSON; account data, a secret for the host). */
    String STORE_KEY = "ark";

    static ArkKeeper create(Store store, Journal journal) {
        return new ArkVault(store, journal);
    }

    /**
     * The Ark kept, or {@code null} when there is none or it lacks what an Emergency Exodus rests on (a file written by
     * another version may lack a field).
     */
    @Nullable Ark kept();

    /** Keeps this Ark in place of the last one; {@code null} forgets it. */
    void keep(@Nullable Ark ark);
}
