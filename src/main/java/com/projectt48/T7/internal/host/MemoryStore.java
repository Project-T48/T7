package com.projectt48.T7.internal.host;

import com.projectt48.T7.host.Store;
import org.jspecify.annotations.Nullable;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** The {@link Store} kept in memory only, behind {@link Store#inMemory()}. */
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
