/*
 *
 */
package com.projectt48.T7.records;

import org.jspecify.annotations.Nullable;

/**
 * Ce que rend un appel de T7 : une valeur, ou un motif d'échec. Jamais les deux, jamais ni l'un ni
 * l'autre.
 *
 * <p>Les échecs métier ne passent pas par des exceptions : un email déjà pris, un groupe inexistant
 * ou une session expirée sont des réponses ordinaires du serveur, pas des incidents. L'appelant
 * teste {@link #successful()} et lit le motif — {@code refused}, {@code var}, {@code session},
 * {@code reseau}, selon le cas.
 */
public record result<T>(@Nullable T value, @Nullable String reason) {

    public static <T> result<T> success(T value) {
        return new result<>(value, null);
    }

    public static <T> result<T> failure(@Nullable String reason) {
        return new result<>(null, reason != null ? reason : "unknown");
    }

    public boolean successful() {
        return reason == null;
    }
}
