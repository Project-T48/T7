package com.projectt48.T7.internal.identity;

import com.projectt48.T7.records.result;
import org.jspecify.annotations.Nullable;

/** What every identity flow asks of an answer. */
final class Answers {

    private Answers() {
    }

    /** A success that carries a value. */
    static boolean succeeded(@Nullable result<?> answer) {
        return answer != null && answer.successful() && answer.value() != null;
    }

    /** The reason of a failed answer, {@code null} for a missing one. */
    static @Nullable String reason(@Nullable result<?> answer) {
        return answer == null ? null : answer.reason();
    }
}
