package com.projectt48.T7.internal.vigil;

import com.projectt48.T7.chat.TempleKey;
import com.projectt48.T7.vigil.VigilPlace;
import org.jspecify.annotations.Nullable;

/**
 * Where the account's ephemeral Vigil goes (owner, 2026-11-22: one for the whole account, whatever server launches
 * it). Pure; T8 {@code MeshPlace} before phase 9 of HiF T8-VERS-T7.md.
 */
final class VigilRules {

    private VigilRules() {
    }

    /** Where the Vigil goes when the account asks for it on {@code target}, living on {@code current}. */
    static VigilPlace place(String current, boolean held, String target) {
        if (sameServer(current, target)) return VigilPlace.HERE;
        return held ? VigilPlace.ELSEWHERE : VigilPlace.MOVED;
    }

    /** Two addresses of the same server ({@code ""} or {@code null} is the main server). */
    static boolean sameServer(@Nullable String one, @Nullable String other) {
        final String left = one == null || one.isEmpty() ? "" : TempleKey.server(one);
        final String right = other == null || other.isEmpty() ? "" : TempleKey.server(other);
        return left.equals(right);
    }
}
