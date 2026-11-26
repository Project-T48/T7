package com.projectt48.T7.host;

import org.jspecify.annotations.Nullable;

import java.util.HashSet;
import java.util.Set;

/** The part of a {@link Store} under one prefix ({@link Store#within}). */
final class ScopedStore implements Store {

    private final Store parent;
    private final String prefix;

    ScopedStore(Store parent, String prefix) {
        if (prefix.isEmpty()) throw new IllegalArgumentException("empty prefix");
        this.parent = parent;
        this.prefix = prefix + ".";
    }

    @Override
    public @Nullable String read(String key) {
        return parent.read(prefix + key);
    }

    @Override
    public void write(String key, @Nullable String value) {
        parent.write(prefix + key, value);
    }

    @Override
    public Set<String> keys() {
        final Set<String> mine = new HashSet<>();
        for (String key : parent.keys()) {
            if (key.startsWith(prefix)) mine.add(key.substring(prefix.length()));
        }
        return mine;
    }
}
