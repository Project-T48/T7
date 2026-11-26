package com.projectt48.T7.testkit;

import com.projectt48.T7.host.Journal;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** A {@link Journal} that keeps every line, for the tests to read back. */
public final class RecordingJournal implements Journal {

    /** One line written. */
    public record Line(Level level, String tag, String message, @Nullable Throwable error) {
    }

    private final List<Line> lines = new ArrayList<>();

    @Override
    public synchronized void log(Level level, String tag, String message, @Nullable Throwable error) {
        lines.add(new Line(level, tag, message, error));
    }

    public synchronized List<Line> lines() {
        return new ArrayList<>(lines);
    }

    /** The lines of this level whose message contains this text. */
    public synchronized List<Line> find(Level level, String part) {
        final List<Line> found = new ArrayList<>();
        for (Line line : lines) {
            if (line.level() == level && line.message().contains(part)) found.add(line);
        }
        return found;
    }
}
