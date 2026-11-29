package com.projectt48.T7.internal.identity;

import com.projectt48.T7.host.Journal;
import com.projectt48.T7.host.Store;
import com.projectt48.T7.identity.Ark;
import com.projectt48.T7.identity.ArkKeeper;
import com.projectt48.T7.identity.DeviceKey;
import com.projectt48.T7.part.meshDocument;
import com.projectt48.T7.records.identityHeld;
import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

/** The Ark and the device key, kept in the host's store as T8 kept them before phase 2 of HiF T8-VERS-T7.md. */
public class ArkVaultTest {

    private final Store store = Store.inMemory();
    private final ArkKeeper keeper = ArkKeeper.create(store, Journal.SILENT);

    private static Ark ark() {
        return Ark.of(new identityHeld("hif1abc", 2, "ca.r.d", "co.p.y", List.of("bi.r.th"), List.of("ro.ta.tion")),
                "https://a.hif.test");
    }

    @Test
    public void anArkKeptIsReadBack() {
        keeper.keep(ark());
        assertEquals(ark(), keeper.kept());
        assertEquals(List.of("bi.r.th", "ro.ta.tion", "ca.r.d"), ArkRules.file(ark()));
    }

    @Test
    public void forgettingTheArkRemovesTheKey() {
        keeper.keep(ark());
        keeper.keep(null);
        assertNull(store.read(ArkKeeper.STORE_KEY));
        assertNull(keeper.kept());
    }

    @Test
    public void anArkWrittenByAnotherVersionWithoutAFieldIsNone() {
        // no chain, no keys, no master, no card: no Emergency Exodus can rest on it
        store.write(ArkKeeper.STORE_KEY, "{\"id\":\"hif1abc\",\"version\":2,\"card\":\"ca.r.d\",\"keys\":[],"
                + "\"master\":\"https://a.hif.test\"}");
        assertNull(keeper.kept());
        store.write(ArkKeeper.STORE_KEY, "{\"id\":\"hif1abc\",\"version\":2,\"card\":\"ca.r.d\",\"chain\":[\"b\"],"
                + "\"master\":\"https://a.hif.test\"}");
        assertNull(keeper.kept());
        store.write(ArkKeeper.STORE_KEY, "{\"id\":\"hif1abc\",\"version\":2,\"chain\":[\"b\"],\"keys\":[],"
                + "\"master\":\"https://a.hif.test\"}");
        assertNull(keeper.kept());
        store.write(ArkKeeper.STORE_KEY, "[1, 2]");
        assertNull(keeper.kept());
    }

    @Test
    public void theArkKeepsTheFieldNamesOfBefore() {
        keeper.keep(ark());
        // T8's KeptIdentity, read by the files T8 already kept (phase 2 changes no file)
        assertEquals("{\"id\":\"hif1abc\",\"version\":2,\"card\":\"ca.r.d\",\"copy\":\"co.p.y\","
                + "\"chain\":[\"bi.r.th\"],\"keys\":[\"ro.ta.tion\"],\"master\":\"https://a.hif.test\"}",
                store.read(ArkKeeper.STORE_KEY));
    }

    @Test
    public void theDeviceKeyIsMadeOnceThenReadBack() {
        final meshDocument.key first = DeviceKey.of(store, Journal.SILENT);
        final meshDocument.key again = DeviceKey.of(store, Journal.SILENT);
        assertArrayEquals(first.seed(), again.seed());
        // T8's IdentityDevice: the seed as a JSON string, base64url
        assertEquals("\"" + meshDocument.base64url(first.seed()) + "\"", store.read(DeviceKey.STORE_KEY));
    }

    @Test
    public void anUnreadableSeedIsReplacedByANewKey() {
        store.write(DeviceKey.STORE_KEY, "\"AAAA\"");
        final meshDocument.key made = DeviceKey.of(store, Journal.SILENT);
        assertNotNull(made);
        assertNotEquals("\"AAAA\"", store.read(DeviceKey.STORE_KEY));
        assertArrayEquals(made.seed(), DeviceKey.of(store, Journal.SILENT).seed());
    }
}
