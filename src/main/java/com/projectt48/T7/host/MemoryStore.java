package com.projectt48.T7.host;

import org.jspecify.annotations.Nullable;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** A {@link Store} kept in memory only: for tests, and for hosts that keep nothing between two starts. */
public final class MemoryStore implements Store {

    private final Map<String, String> values = new ConcurrentHashMap<>();

    @Override
    public @Nullable String read(String key) {
        return values.get(key);
    }

    @Override
    public void write(String key, @Nullable String value) {
        if (value == null) values.remove(key);
        else values.put(key, value);
    }

    @Override
    public Set<String> keys() {
        return new HashSet<>(values.keySet());
    }

    @Override
    public void clear() {
        values.clear();
    }
}
