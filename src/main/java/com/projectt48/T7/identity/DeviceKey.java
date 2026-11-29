package com.projectt48.T7.identity;

import com.projectt48.T7.host.Journal;
import com.projectt48.T7.host.Store;
import com.projectt48.T7.internal.identity.DeviceKeys;
import com.projectt48.T7.part.meshDocument;

/**
 * The device key of this installation for the identity (HiF IDENTITY.md §5.7): an Ed25519 key made on the phone and
 * never sent, whose public half the master lists in the card. It signs the consent to an Emergency Exodus.
 *
 * <p>Its own key, not the one of the serverless groups: those files have their own writer, and the two keys need not
 * be the same (HiF only checks that the consent is signed by a key of the card). A secret for the host, erased at
 * logout: the next login by password registers a new one, which replaces the old one in the card.
 *
 * <p>T8 {@code identity.IdentityDevice} before phase 2 of HiF T8-VERS-T7.md.
 */
public interface DeviceKey {

    /** The key of the seed in the host's {@link Store} (a JSON string, base64url). */
    String STORE_KEY = "deviceKey";

    /** The key, made now if the store has none (or one it cannot read); blocks on the store. */
    static meshDocument.key of(Store store, Journal journal) {
        return DeviceKeys.of(store, journal);
    }
}
