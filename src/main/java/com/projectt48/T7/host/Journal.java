package com.projectt48.T7.host;

import org.jspecify.annotations.Nullable;

/**
 * Where T7 writes what it does: the host's log.
 *
 * <p>Phase 0 of the T8 → T7 migration (HiF T8-VERS-T7.md): the client state T7 takes over must keep the journals T8
 * writes today. The host decides where a line goes (Logcat on Android, with the tags T8 already uses — {@code T8Login},
 * {@code T8Typing}, {@code T8Purchase}…; a file or the console elsewhere). T7 only says what happened.
 *
 * <p>A line never carries a secret (password, key, token) nor the text of a message: the same rule as T8's journals.
 *
 * <p>Implementations must accept calls from any thread, and must not throw.
 */
@FunctionalInterface
public interface Journal {

    /** How much a line matters. */
    enum Level {
        DEBUG, INFO, WARN, ERROR
    }

    /** A journal that writes nothing, for hosts that do not want one. */
    Journal SILENT = (level, tag, message, error) -> {
    };

    /**
     * Writes one line.
     *
     * @param level   how much it matters
     * @param tag     the channel, the Logcat tag on Android ({@code T8Typing}, {@code T7}…)
     * @param message what happened, in one sentence
     * @param error   the cause, when there is one
     */
    void log(Level level, String tag, String message, @Nullable Throwable error);

    default void debug(String tag, String message) {
        log(Level.DEBUG, tag, message, null);
    }

    default void info(String tag, String message) {
        log(Level.INFO, tag, message, null);
    }

    default void warn(String tag, String message) {
        log(Level.WARN, tag, message, null);
    }

    default void warn(String tag, String message, @Nullable Throwable error) {
        log(Level.WARN, tag, message, error);
    }

    default void error(String tag, String message, @Nullable Throwable error) {
        log(Level.ERROR, tag, message, error);
    }

    /**
     * Writes one line and swallows whatever the host's journal throws: a failing journal must never stop T7.
     */
    static void safely(Journal journal, Level level, String tag, String message, @Nullable Throwable error) {
        try {
            journal.log(level, tag, message, error);
        } catch (RuntimeException | LinkageError ignored) {
            // nothing left to tell it with
        }
    }
}
