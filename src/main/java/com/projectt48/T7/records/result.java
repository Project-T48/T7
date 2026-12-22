/*
 *
 */
package com.projectt48.T7.records;

import org.jspecify.annotations.Nullable;

/**
 * What a T7 call returns: a value, or a failure reason. Never both, never neither.
 *
 * <p>Business failures do not go through exceptions: an email already taken, a group that does not exist or an
 * expired session are ordinary answers of the server, not incidents. The caller tests {@link #successful()} and reads
 * the reason — {@code refused}, {@code var}, {@code session}, {@code reseau}, depending on the case.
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
