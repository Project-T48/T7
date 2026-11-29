package com.projectt48.T7.internal.host;

import com.projectt48.T7.host.Journal;
import com.projectt48.T7.host.Store;
import com.projectt48.T7.host.StoreOpening;
import com.projectt48.T7.testkit.RecordingJournal;
import org.junit.Test;

import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * The numbered format of what T7 keeps: a change erases instead of converting, and the user logs in again (owner's
 * choice M4 of 2026-11-26).
 */
public class StoreFormatTest {

    @Test
    public void anEmptyStoreReceivesTheFormatWithoutErasing() {
        final Store store = new MemoryStore();
        final RecordingJournal journal = new RecordingJournal();
        final StoreOpening opening = StoreFormat.open(store, journal, 3);
        assertFalse(opening.erased());
        assertEquals(0, opening.found());
        assertEquals("3", store.read(StoreFormat.KEY));
        assertEquals(1, journal.find(Journal.Level.INFO, "format 3 written").size());
    }

    @Test
    public void theSameFormatKeepsEverything() {
        final Store store = new MemoryStore();
        store.write(StoreFormat.KEY, "3");
        store.write("drafts", "{}");
        final StoreOpening opening = StoreFormat.open(store, new RecordingJournal(), 3);
        assertFalse(opening.erased());
        assertEquals(3, opening.found());
        assertEquals("{}", store.read("drafts"));
    }

    @Test
    public void anOlderFormatIsErasedAndTheUserLogsInAgain() {
        final Store store = new MemoryStore();
        store.write(StoreFormat.KEY, "2");
        store.write("drafts", "{}");
        ScopedStore.of(store, "sanctuary").write("keys", "old");
        final RecordingJournal journal = new RecordingJournal();

        final StoreOpening opening = StoreFormat.open(store, journal, 3);

        assertTrue(opening.erased());
        assertEquals(2, opening.found());
        assertEquals(Set.of(StoreFormat.KEY), store.keys());
        assertEquals("3", store.read(StoreFormat.KEY));
        assertEquals(1, journal.find(Journal.Level.WARN, "format 2 found, 3 expected").size());
    }

    @Test
    public void aNewerFormatIsErasedToo() {
        final Store store = new MemoryStore();
        store.write(StoreFormat.KEY, "9");
        store.write("drafts", "{}");
        assertTrue(StoreFormat.open(store, new RecordingJournal(), 3).erased());
        assertEquals(Set.of(StoreFormat.KEY), store.keys());
    }

    @Test
    public void contentWithoutANumberIsErased() {
        final Store store = new MemoryStore();
        store.write("drafts", "{}");
        final RecordingJournal journal = new RecordingJournal();
        final StoreOpening opening = StoreFormat.open(store, journal, 3);
        assertTrue(opening.erased());
        assertEquals(0, opening.found());
        assertEquals(1, journal.find(Journal.Level.WARN, "format absent found").size());
    }

    @Test
    public void anUnreadableNumberCountsAsNone() {
        final Store store = new MemoryStore();
        store.write(StoreFormat.KEY, "three");
        final StoreOpening opening = StoreFormat.open(store, new RecordingJournal(), 3);
        assertTrue(opening.erased());
        assertEquals(0, opening.found());
    }

    @Test
    public void aFailingJournalDoesNotStopTheOpening() {
        final Store store = new MemoryStore();
        store.write("drafts", "{}");
        final Journal broken = (level, tag, message, error) -> {
            throw new IllegalStateException("journal down");
        };
        assertTrue(StoreFormat.open(store, broken, 3).erased());
        assertEquals("3", store.read(StoreFormat.KEY));
    }

    @Test
    public void theRealFormatIsTheFirstOne() {
        assertEquals(1, StoreFormat.CURRENT);
        assertFalse(StoreFormat.open(new MemoryStore(), Journal.SILENT).erased());
    }

    @Test
    public void theHostChecksThroughTheAliasOfStore() {
        final MemoryStore store = new MemoryStore();
        store.write("limbo", "[]");
        final StoreOpening opening = Store.openFormat(store, Journal.SILENT);
        assertTrue("content without a number: erased, the user logs in again (phase 8)", opening.erased());
        assertEquals(StoreFormat.CURRENT, opening.current());
        assertEquals(Set.of(Store.FORMAT_KEY), store.keys());
        assertFalse("the next start finds the current number", Store.openFormat(store, Journal.SILENT).erased());
    }
}
