package com.projectt48.T7.records;

import org.jspecify.annotations.Nullable;

/**
 * What a HiF says of itself before a T8 takes it as its master server (APRES-TESTS.md §7): the user typed its
 * address, T8 shows this card and the user confirms; T8 then keeps the key id and can tell later when the server
 * answering at that address signs with another key.
 *
 * @param idHiF  the instance id of the server
 * @param origin its public HTTPS address ({@code https://host[:port]}), empty while the server has none set
 * @param kid    the id of the key the server signs with (base32 of a SHA-256 prefix), {@code null} when it did not say
 * @param major  its major version (owner, 2026-11-16: an identity is shared only between HiF of the same major
 *               version); 0 when it did not say
 * @param profile the identity of the instance: name, description, version of its logo (HiF beta-61); never
 *                {@code null}, {@link instanceProfile#NONE} when it said nothing
 */
public record serverCard(String idHiF, String origin, @Nullable String kid, int major, instanceProfile profile) {

    public serverCard {
        if (profile == null) profile = instanceProfile.NONE;
    }

    /** A card that does not say the identity of the instance. */
    public serverCard(String idHiF, String origin, @Nullable String kid, int major) {
        this(idHiF, origin, kid, major, instanceProfile.NONE);
    }

    /** A card that does not say the major version. */
    public serverCard(String idHiF, String origin, @Nullable String kid) {
        this(idHiF, origin, kid, 0);
    }

    /** The key id as the user reads it: groups of four characters, as HiF shows it ({@code MasterHistory}). */
    public String fingerprint() {
        if (kid == null || kid.isEmpty()) return "";
        final StringBuilder text = new StringBuilder();
        for (int i = 0; i < kid.length(); i += 4) {
            // length(), not isEmpty(): StringBuilder.isEmpty is API 35, T8 died on it under Android 10 and 13
            if (text.length() > 0) text.append(' ');
            text.append(kid, i, Math.min(kid.length(), i + 4));
        }
        return text.toString();
    }

    /** Does the server sign with a key: a card without one cannot be pinned. */
    public boolean hasKey() {
        return kid != null && !kid.isBlank();
    }
}
