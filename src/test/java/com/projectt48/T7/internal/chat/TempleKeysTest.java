package com.projectt48.T7.internal.chat;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

import com.projectt48.T7.chat.TempleKey;

import org.junit.Test;

/** The key of what comes from a Temple (T8 {@code InstanceKey} before phase 2 of HiF T8-VERS-T7.md). */
public class TempleKeysTest {

    @Test
    public void theSanctuaryKeepsTheIdAlone() {
        assertEquals("g1", TempleKey.of(null, "g1"));
        assertEquals("g1", TempleKey.of("", "g1"));
        assertEquals("g1", TempleKey.of("  ", "g1"));
    }

    @Test
    public void anotherTempleKeysByItsCanonicalAddress() {
        assertEquals(TempleKey.server("https://Other.example/") + TempleKey.SEPARATOR + "g1",
                TempleKey.of("https://Other.example/", "g1"));
        assertEquals("the way the address is written does not count",
                TempleKey.of("https://other.example", "g1"), TempleKey.of("https://OTHER.example:443/", "g1"));
        assertNotEquals("two Temples, two keys", TempleKey.of("https://a.example", "g1"),
                TempleKey.of("https://b.example", "g1"));
    }
}
