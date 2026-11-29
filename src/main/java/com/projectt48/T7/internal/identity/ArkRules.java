package com.projectt48.T7.internal.identity;

import com.projectt48.T7.identity.Ark;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** What the flows read in an {@link Ark}. */
final class ArkRules {

    private ArkRules() {
    }

    /** Does the Ark hold what an Emergency Exodus rests on? A file written by another version may lack a field. */
    static boolean complete(@Nullable Ark ark) {
        return ark != null && ark.id() != null && ark.card() != null && !ark.chain().isEmpty() && ark.master() != null;
    }

    /** The identity file a server checks: the chain, the documents of keys, the card. */
    static List<String> file(Ark ark) {
        final List<String> file = new ArrayList<>(ark.chain());
        file.addAll(ark.keys());
        if (ark.card() != null) file.add(ark.card());
        return file;
    }
}
