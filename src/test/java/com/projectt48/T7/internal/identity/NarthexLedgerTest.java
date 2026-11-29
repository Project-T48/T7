package com.projectt48.T7.internal.identity;

import com.projectt48.T7.host.Journal;
import com.projectt48.T7.host.Store;
import com.projectt48.T7.identity.NarthexBook;
import com.projectt48.T7.identity.NarthexVisit;
import org.jspecify.annotations.Nullable;
import org.junit.Test;

import java.net.URI;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * The Narthexes visited and the points last read on each (owner, 2026-11-16).
 *
 * <p>T8 {@code identity.InstanceBookTest} before phase 2 of HiF T8-VERS-T7.md.
 */
public class NarthexLedgerTest {

    /** A store in memory that counts its writes. */
    private static final class Counting implements Store {
        private final Store memory = Store.inMemory();
        int writes;

        @Override
        public @Nullable String read(String key) {
            return memory.read(key);
        }

        @Override
        public void write(String key, @Nullable String value) {
            writes++;
            memory.write(key, value);
        }

        @Override
        public Set<String> keys() {
            return memory.keys();
        }
    }

    /** « host[:port] », as the app reads an address. */
    private static @Nullable String authority(String server) {
        try {
            return URI.create(server).getRawAuthority();
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private final Counting store = new Counting();
    private final NarthexBook book = NarthexBook.create(store, Journal.SILENT, NarthexLedgerTest::authority);

    private static NarthexVisit visit(String server, @Nullable Double points, long seenAt) {
        return new NarthexVisit(server, "fp", points, "esZ6eR29", seenAt);
    }

    @Test
    public void noFileMeansNoNarthex() {
        assertTrue(book.list().isEmpty());
    }

    @Test
    public void aNewVisitReplacesTheLastOneToTheSameServerWhateverWayItsAddressIsWritten() {
        book.record(visit("https://b.example:8443/", 12.5, 1));
        book.record(visit("https://B.example:8443", 40.0, 2));
        final List<NarthexVisit> visits = book.list();
        assertEquals(1, visits.size());
        assertEquals(Double.valueOf(40.0), visits.get(0).points());
        assertEquals(2, visits.get(0).seenAt());
    }

    @Test
    public void pointsThatCouldNotBeReadStayUnknown() {
        book.record(visit("https://b.example", null, 1));
        assertNull(book.list().get(0).points());
    }

    @Test
    public void theNarthexesComeByAddress() {
        book.record(visit("https://c.example", 1.0, 1));
        book.record(visit("https://a.example", 2.0, 2));
        book.record(visit("https://b.example", 3.0, 3));
        final List<String> servers = new ArrayList<>();
        for (NarthexVisit visit : book.list()) servers.add(visit.server());
        assertEquals(Arrays.asList("https://a.example", "https://b.example", "https://c.example"), servers);
    }

    @Test
    public void removingForgetsOnlyThatServer() {
        book.record(visit("https://a.example", 2.0, 1));
        book.record(visit("https://b.example", 3.0, 2));
        book.remove("https://A.example/");
        assertEquals(1, book.list().size());
        assertEquals("https://b.example", book.list().get(0).server());
    }

    @Test
    public void removingTheLastServerRemovesTheKey() {
        book.record(visit("https://a.example", 2.0, 1));
        book.remove("https://a.example");
        assertNull(store.read(NarthexBook.STORE_KEY));
        assertTrue(book.list().isEmpty());
    }

    @Test
    public void removingAServerNotInTheListWritesNothing() {
        book.record(visit("https://a.example", 2.0, 1));
        final int writes = store.writes;
        book.remove("https://z.example");
        assertEquals(writes, store.writes);
    }

    @Test
    public void anEntryWithoutAddressIsLeftOut() {
        store.write(NarthexBook.STORE_KEY, "[{\"server\":\"\",\"points\":1.0,\"seenAt\":1},null,"
                + "{\"server\":\"https://a.example\",\"fingerprint\":\"fp\",\"points\":2.0,\"seenAt\":2}]");
        assertEquals(1, book.list().size());
    }

    @Test
    public void aMissingFingerprintReadsEmpty() {
        store.write(NarthexBook.STORE_KEY, "[{\"server\":\"https://a.example\",\"seenAt\":2}]");
        assertEquals("", book.list().get(0).fingerprint());
    }

    @Test
    public void theListKeepsTheFieldNamesOfBefore() {
        book.record(new NarthexVisit("https://a.example", "fp", 2.5, "c4", 7));
        // T8's KnownInstance, read by the files T8 already kept (phase 2 changes no file)
        assertEquals("[{\"server\":\"https://a.example\",\"fingerprint\":\"fp\",\"points\":2.5,\"circle\":\"c4\","
                + "\"seenAt\":7}]", store.read(NarthexBook.STORE_KEY));
    }
}
