package com.projectt48.T7.internal.host;

import com.projectt48.T7.host.Journal;
import org.jspecify.annotations.Nullable;

/** How T7's own code writes to the host's {@link Journal}: never letting a failing journal stop it. */
public final class Journals {

    private Journals() {
    }

    /** Writes one line and swallows whatever the host's journal throws. */
    public static void safely(Journal journal, Journal.Level level, String tag, String message, @Nullable Throwable error) {
        try {
            journal.log(level, tag, message, error);
        } catch (RuntimeException | LinkageError ignored) {
            // nothing left to tell it with
        }
    }

    public static void info(Journal journal, String tag, String message) {
        safely(journal, Journal.Level.INFO, tag, message, null);
    }

    public static void warn(Journal journal, String tag, String message, @Nullable Throwable error) {
        safely(journal, Journal.Level.WARN, tag, message, error);
    }

    public static void error(Journal journal, String tag, String message, @Nullable Throwable error) {
        safely(journal, Journal.Level.ERROR, tag, message, error);
    }
}
