package com.projectt48.T7.identity;

import com.projectt48.T7.records.identityHeld;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * The Ark: what the master gave of the account's identity at the last login by password (HiF IDENTITY.md §5.1, §5.3,
 * §5.7), the chain, the documents of keys, the card (with the devices that may consent to an Emergency Exodus) and the
 * copy of the account. Kept on the phone ({@link ArkKeeper}) so that an Emergency Exodus stays possible when the master
 * can no longer be reached. Account data (the copy holds the address, the name, the birth date): the host keeps it
 * encrypted and erases it at logout.
 *
 * <p>T8 {@code identity.KeptIdentity} before phase 2 of HiF T8-VERS-T7.md.
 *
 * @param copy   the copy of the account, {@code null} when the master gave none
 * @param master the address of the master that gave them, as the host calls it
 */
public record Ark(@Nullable String id, long version, @Nullable String card, @Nullable String copy, List<String> chain,
                  List<String> keys, @Nullable String master) {

    public Ark {
        chain = chain == null ? List.of() : List.copyOf(chain);
        keys = keys == null ? List.of() : List.copyOf(keys);
    }

    /** What {@code master} just gave. */
    public static Ark of(identityHeld held, String master) {
        return new Ark(held.id(), held.version(), held.card(), held.copy(), held.chain(), held.keys(), master);
    }
}
