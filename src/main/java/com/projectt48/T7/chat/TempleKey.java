package com.projectt48.T7.chat;

import com.projectt48.T7.internal.chat.TempleKeys;
import org.jspecify.annotations.Nullable;

/**
 * The id of a Temple and the key of what comes from it (HiF APRES-TESTS.md §20, owner, 2026-11-17: the public address
 * is the id of a Temple). Two Temples may give the same id to two groups: everything a client keeps about another
 * Temple is keyed by (address, id).
 *
 * <p>What the Sanctuary gives (drafts, Limbo, Herald) keeps the id alone: those stores hold only what comes from it,
 * and they are erased when the account signs out, which it always does before calling another Sanctuary.
 *
 * <p>T8 {@code InstanceKey} before phase 2 of HiF T8-VERS-T7.md.
 */
public interface TempleKey {

    /** Between the address and the id; never in an address written the canonical way. */
    char SEPARATOR = '|';

    /** The id of a Temple: its public address written the canonical way (case, final slash, port 443 do not count). */
    static String server(String address) {
        return TempleKeys.server(address);
    }

    /** The key of {@code id} from the Temple at {@code address}; {@code null} or blank for the Sanctuary. */
    static String of(@Nullable String address, String id) {
        return TempleKeys.of(address, id);
    }
}
