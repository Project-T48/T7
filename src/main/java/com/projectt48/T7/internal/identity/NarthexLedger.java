package com.projectt48.T7.internal.identity;

import com.google.gson.reflect.TypeToken;
import com.projectt48.T7.host.Journal;
import com.projectt48.T7.host.Store;
import com.projectt48.T7.identity.NarthexBook;
import com.projectt48.T7.identity.NarthexVisit;
import com.projectt48.T7.internal.host.Stored;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;

/** The {@link NarthexBook}, a JSON list in the host's store under {@link NarthexBook#STORE_KEY}. */
public final class NarthexLedger implements NarthexBook {

    private final Stored<ArrayList<NarthexEntry>> stored;
    private final Function<String, @Nullable String> authority;

    public NarthexLedger(Store store, Journal journal, Function<String, @Nullable String> authority) {
        this.stored = Stored.of(store, STORE_KEY, new TypeToken<ArrayList<NarthexEntry>>() {
        }.getType(), journal);
        this.authority = authority;
    }

    @Override
    public List<NarthexVisit> list() {
        final List<NarthexVisit> visits = new ArrayList<>();
        final @Nullable ArrayList<NarthexEntry> entries = stored.load();
        if (entries != null) {
            for (NarthexEntry entry : entries) {
                final @Nullable NarthexVisit visit = entry == null ? null : entry.visit();
                if (visit != null) visits.add(visit);
            }
        }
        visits.sort(Comparator.comparing(visit -> key(visit.server())));
        return visits;
    }

    @Override
    public void record(NarthexVisit visited) {
        final List<NarthexVisit> visits = list();
        visits.removeIf(visit -> key(visit.server()).equals(key(visited.server())));
        visits.add(visited);
        save(visits);
    }

    @Override
    public void remove(String server) {
        final List<NarthexVisit> visits = list();
        if (visits.removeIf(visit -> key(visit.server()).equals(key(server)))) save(visits);
    }

    /** An empty list removes the key, as T8 removed the file. */
    private void save(List<NarthexVisit> visits) {
        if (visits.isEmpty()) {
            stored.remove();
            return;
        }
        final ArrayList<NarthexEntry> entries = new ArrayList<>();
        for (NarthexVisit visit : visits) entries.add(new NarthexEntry(visit));
        stored.save(entries);
    }

    private String key(String server) {
        final @Nullable String value = authority.apply(server);
        return value == null ? server : value.toLowerCase(Locale.ROOT);
    }
}
