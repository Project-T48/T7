package com.projectt48.T7.internal.host;

import com.google.gson.reflect.TypeToken;
import com.projectt48.T7.host.Journal;
import com.projectt48.T7.host.Store;
import com.projectt48.T7.records.formerState;
import com.projectt48.T7.testkit.RecordingJournal;
import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

/** A typed value kept as JSON in the store. */
public class StoredTest {

    @Test
    public void aRecordIsKeptAndReadBack() {
        final Store store = new MemoryStore();
        final Stored<formerState> stored = Stored.of(store, "former", formerState.class, Journal.SILENT);
        stored.save(new formerState("frozen", 7, true));
        assertEquals(new formerState("frozen", 7, true), stored.load());
    }

    @Test
    public void aGenericListIsKeptAndReadBack() {
        final Store store = new MemoryStore();
        final Stored<List<String>> stored = Stored.of(store, "groups",
                new TypeToken<List<String>>() { }.getType(), Journal.SILENT);
        stored.save(List.of("g1", "g2"));
        assertEquals(List.of("g1", "g2"), stored.load());
    }

    @Test
    public void nothingKeptReadsAsAbsent() {
        assertNull(Stored.of(new MemoryStore(), "former", formerState.class, Journal.SILENT).load());
    }

    @Test
    public void savingNullOrRemovingTakesTheKeyAway() {
        final Store store = new MemoryStore();
        final Stored<formerState> stored = Stored.of(store, "former", formerState.class, Journal.SILENT);
        stored.save(new formerState("frozen", 7, true));
        stored.save(null);
        assertNull(store.read("former"));
        stored.save(new formerState("frozen", 7, true));
        stored.remove();
        assertNull(store.read("former"));
    }

    @Test
    public void anUnreadableValueReadsAsAbsentAndIsJournaled() {
        final Store store = new MemoryStore();
        store.write("former", "{ cut by a crash");
        final RecordingJournal journal = new RecordingJournal();
        assertNull(Stored.of(store, "former", formerState.class, journal).load());
        assertEquals(1, journal.find(Journal.Level.WARN, "« former » cannot be read").size());
    }

    @Test
    public void theValueLivesInThePartItWasGiven() {
        final Store store = new MemoryStore();
        Stored.of(ScopedStore.of(store, "shrine-b"), "groups", new TypeToken<List<String>>() { }.getType(), Journal.SILENT)
                .save(List.of("g1"));
        assertEquals("[\"g1\"]", store.read("shrine-b.groups"));
    }
}
