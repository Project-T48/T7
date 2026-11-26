package com.projectt48.T7.internal.host;

import com.projectt48.T7.host.Store;
import org.jspecify.annotations.Nullable;

import java.util.HashSet;
import java.util.Set;

/**
 * The part of a {@link Store} whose keys start with one prefix, seen as a store of its own: one per Temple, for
 * instance. Clearing it removes only its keys.
 */
public final class ScopedStore implements Store {

    private final Store parent;
    private final String prefix;

    private ScopedStore(Store parent, String prefix) {
        this.parent = parent;
        this.prefix = prefix + ".";
    }

    /**
     * @param prefix a non-empty prefix; a separator ({@code "."}) is added after it
     */
    public static Store of(Store parent, String prefix) {
        if (prefix.isEmpty()) throw new IllegalArgumentException("empty prefix");
        return new ScopedStore(parent, prefix);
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
