package com.projectt48.T7.internal.account;

import com.projectt48.T6.model.modelCircle;
import com.projectt48.T6.model.modelCircleRights;
import com.projectt48.T7.account.AccountState;
import com.projectt48.T7.host.Journal;
import com.projectt48.T7.host.Store;
import com.projectt48.T7.testkit.RecordingJournal;
import org.jspecify.annotations.Nullable;
import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * The account's values kept in the host's store (HiF T8-VERS-T7.md, phase 8): T8's preferences until then. What cannot
 * be read counts as absent, as the host showed before the first reading.
 */
public class StoredAccountTest {

    private final Store store = Store.inMemory();
    private final RecordingJournal journal = new RecordingJournal();
    private @Nullable String account = "ada";
    private final AccountState state = AccountState.create(store, () -> account, journal, () -> {
    });

    private static modelCircle circle(String id) {
        final modelCircle circle = new modelCircle();
        circle.setIdCircle(id);
        return circle;
    }

    @Test
    public void nothingKeptReadsAsBeforeTheFirstReading() {
        assertNull(state.rights());
        assertEquals(0, state.points(), 0);
        assertTrue(state.circles().isEmpty());
        assertTrue(store.keys().isEmpty());
    }

    @Test
    public void theValuesAreKeptUnderTheirKeysAndReadBack() {
        state.points(125.5);
        state.circles(List.of(circle("free"), circle("gold")));
        assertEquals(125.5, state.points(), 0);
        assertEquals(List.of("free", "gold"), state.circles().stream().map(modelCircle::getIdCircle).toList());
        assertEquals("125.5", store.read(AccountState.POINTS_KEY));
        assertTrue(store.read(AccountState.CIRCLES_KEY).contains("\"idCircle\":\"gold\""));

        // a new state over the same store: what survives a restart
        final AccountState again = AccountState.create(store, () -> account, journal, () -> {
        });
        assertEquals(125.5, again.points(), 0);
        assertEquals(2, again.circles().size());
    }

    @Test
    public void theRightsKeptAreTheOnesHiFComputed() {
        store.write(AccountState.RIGHTS_KEY,
                "{\"idCircle\":\"free\",\"lawLevel\":1,\"timeDisplay\":14400000,\"sizeExtraUser\":2}");
        final modelCircleRights rights = state.rights();
        assertEquals("free", rights.idCircle());
        assertEquals(14_400_000L, rights.timeDisplay());
        assertEquals(2, rights.sizeExtraUser());
    }

    @Test
    public void thePointsT8WroteBeforePhase8AreReadToo() {
        // T8 wrote a Float: Gson gives the same text
        store.write(AccountState.POINTS_KEY, "12.5");
        assertEquals(12.5, state.points(), 0);
    }

    @Test
    public void anUnreadableValueCountsAsAbsentAndIsJournaled() {
        store.write(AccountState.POINTS_KEY, "{not a number");
        store.write(AccountState.CIRCLES_KEY, "[1, ");
        assertEquals(0, state.points(), 0);
        assertTrue(state.circles().isEmpty());
        assertEquals(2, journal.find(Journal.Level.WARN, "cannot be read").size());
    }

    @Test
    public void aNullInTheCatalogueIsNeverShown() {
        store.write(AccountState.CIRCLES_KEY, "[{\"idCircle\":\"free\"}, null]");
        assertEquals(1, state.circles().size());
    }
}
