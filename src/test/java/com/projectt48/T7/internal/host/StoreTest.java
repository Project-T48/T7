package com.projectt48.T7.internal.host;

import com.projectt48.T7.host.Store;
import org.junit.Test;

import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

/** The store of the client state and its parts (HiF T8-VERS-T7.md, phase 0). */
public class StoreTest {

    @Test
    public void aValueWrittenIsReadBackAndNullRemovesIt() {
        final Store store = new MemoryStore();
        store.write("groups", "[1,2]");
        assertEquals("[1,2]", store.read("groups"));
        store.write("groups", null);
        assertNull(store.read("groups"));
        assertTrue(store.keys().isEmpty());
    }

    @Test
    public void thePartOfATempleSeesOnlyItsOwnKeys() {
        final Store store = new MemoryStore();
        final Store sanctuary = ScopedStore.of(store, "sanctuary");
        final Store shrine = ScopedStore.of(store, "shrine-b");
        sanctuary.write("keys", "a");
        shrine.write("keys", "b");
        store.write("t7.format", "1");

        assertEquals("a", sanctuary.read("keys"));
        assertEquals("b", shrine.read("keys"));
        assertEquals(Set.of("keys"), sanctuary.keys());
        assertEquals(Set.of("sanctuary.keys", "shrine-b.keys", "t7.format"), store.keys());
    }

    @Test
    public void clearingAPartLeavesTheRestOfTheStore() {
        final Store store = new MemoryStore();
        ScopedStore.of(store, "sanctuary").write("keys", "a");
        ScopedStore.of(store, "shrine-b").write("keys", "b");
        ScopedStore.of(store, "sanctuary").clear();
        assertEquals(Set.of("shrine-b.keys"), store.keys());
    }

    @Test
    public void partsNestWithoutMixingTheirKeys() {
        final Store store = new MemoryStore();
        ScopedStore.of(ScopedStore.of(store, "shrine-b"), "drafts").write("g1", "text");
        assertEquals("text", store.read("shrine-b.drafts.g1"));
        assertEquals(Set.of("drafts.g1"), ScopedStore.of(store, "shrine-b").keys());
    }

    @Test
    public void anEmptyPrefixIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> ScopedStore.of(new MemoryStore(), ""));
    }
}
