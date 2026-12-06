package com.projectt48.T7.internal.account;

import com.projectt48.T6.model.modelCircle;
import com.projectt48.T6.model.modelCircleRights;
import com.projectt48.T6.model.modelUserWs;
import com.projectt48.T7.account.AccountState;
import com.projectt48.T7.account.CircleRule;
import com.projectt48.T7.chat.UserDirectory;
import com.projectt48.T7.host.Journal;
import com.projectt48.T7.records.result;
import com.projectt48.T7.testkit.RecordingJournal;
import org.jspecify.annotations.Nullable;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * The account's rights and points, read again on HiF (defect D1 of the tests of 2026-11-23: the points follow the
 * rights), and the circle rule of any account (T8's CircleRightsSync and fonctionCompilCircleRule before phase 5).
 */
public class AccountLedgerTest {

    private static final long HOUR = 3_600_000L;

    private final RecordingJournal journal = new RecordingJournal();
    private final Keeper keeper = new Keeper();
    private int rightsChanged;
    private final AccountLedger ledger = new AccountLedger(keeper, journal, () -> rightsChanged++);
    private final List<String> requested = new ArrayList<>();
    private final UserDirectory users = UserDirectory.create(new UserDirectory.Requester() {
        @Override
        public boolean canRequest() {
            return true;
        }

        @Override
        public void send(List<String> idUsers) {
            requested.addAll(idUsers);
        }
    }, () -> true);

    /** Keeps what the ledger gives, as the host's preferences do. */
    static final class Keeper implements AccountLedger.Keeper {
        @Nullable String account = "ada";
        @Nullable modelCircleRights rights;
        double points = -1;
        List<modelCircle> circles = List.of(circle("free", 1, 2 * HOUR), circle("gold", 3, 24 * HOUR));

        @Override
        public @Nullable String account() {
            return account;
        }

        @Override
        public @Nullable modelCircleRights rights() {
            return rights;
        }

        @Override
        public void rights(modelCircleRights rights) {
            this.rights = rights;
        }

        @Override
        public void points(double points) {
            this.points = points;
        }

        @Override
        public double points() {
            return points;
        }

        @Override
        public List<modelCircle> circles() {
            return circles;
        }

        @Override
        public void circles(List<modelCircle> circles) {
            this.circles = circles;
        }
    }

    /** HiF as the scenario sets it: what it answers, and the order it was asked. */
    static final class Hif implements AccountLedger.Reader {
        final List<String> asked = new ArrayList<>();
        @Nullable modelCircleRights rights = ada();
        @Nullable Double points = 125.5;

        @Override
        public result<modelCircleRights> rights(String idUser) {
            asked.add("rights " + idUser);
            return rights == null ? result.failure("unreachable") : result.success(rights);
        }

        @Override
        public result<Double> points(String idUser) {
            asked.add("points " + idUser);
            return points == null ? result.failure("unreachable") : result.success(points);
        }
    }

    private static modelCircle circle(String id, int lawLevel, long timeDisplays) {
        final modelCircle circle = new modelCircle();
        circle.setIdCircle(id);
        circle.setLawLevel(lawLevel);
        circle.setTimeDisplays(timeDisplays);
        return circle;
    }

    /** Ada's rights according to HiF: she holds « free » and bought the display time of « gold ». */
    private static modelCircleRights ada() {
        return new modelCircleRights("free", 1, false, false, 4 * HOUR, 2, 1, 5, List.of("imageMedia"));
    }

    private static modelUserWs profile(String id) {
        final modelUserWs user = new modelUserWs();
        user.setIdUser(id);
        return user;
    }

    @Test
    public void theRightsThenThePointsAreKept() {
        final Hif hif = new Hif();
        assertTrue(ledger.refresh(hif, "ada"));
        assertEquals(List.of("rights ada", "points ada"), hif.asked);
        assertEquals("free", keeper.rights.idCircle());
        assertEquals(125.5, keeper.points, 0);
        assertEquals("the real-time connections follow the circle", 1, rightsChanged);
    }

    @Test
    public void thePointsAreReadEvenWhenTheRightsAreNot() {
        final Hif hif = new Hif();
        hif.rights = null;
        assertFalse(ledger.refresh(hif, "ada"));
        assertEquals("D1: the points follow anyway", 125.5, keeper.points, 0);
        assertNull("a failure keeps what was known", keeper.rights);
        assertEquals(0, rightsChanged);
        assertEquals(1, journal.find(Journal.Level.WARN, "droits de cercle non relus : unreachable").size());
    }

    /** Owner, 2026-12-06: « perdre la connexion au serveur fait perdre les données (cercle user) ». */
    @Test
    public void anAnswerWithoutTheHeldCircleKeepsTheRightsKnown() {
        final Hif hif = new Hif();
        assertTrue(ledger.refresh(hif, "ada"));
        hif.rights = new modelCircleRights("", 0, false, false, 0, 0, 0, 0, List.of());
        assertFalse(ledger.refreshRights(hif, "ada"));
        assertEquals("free", keeper.rights.idCircle());
        assertEquals(4 * HOUR, keeper.rights.timeDisplay());
        assertEquals("nothing changed: the connections stay", 1, rightsChanged);
        assertEquals(1, journal.find(Journal.Level.WARN, "droits reçus sans cercle tenu").size());
    }

    @Test
    public void aFirstAnswerWithoutCircleIsStillTakenAndANewCircleReplacesTheOld() {
        final Hif hif = new Hif();
        hif.rights = new modelCircleRights(null, 0, false, false, 0, 0, 0, 0, List.of());
        assertTrue("nothing kept yet: the answer is all there is", ledger.refreshRights(hif, "ada"));
        hif.rights = ada();
        assertTrue(ledger.refreshRights(hif, "ada"));
        hif.rights = new modelCircleRights("gold", 2, false, false, HOUR, 2, 1, 5, List.of());
        assertTrue(ledger.refreshRights(hif, "ada"));
        assertEquals("gold", keeper.rights.idCircle());
    }

    @Test
    public void aFailedReadingKeepsTheKnownPoints() {
        keeper.points = 7;
        final Hif hif = new Hif();
        hif.points = null;
        assertFalse(ledger.refreshPoints(hif, "ada"));
        assertEquals(7, keeper.points, 0);
        assertEquals(1, journal.find(Journal.Level.WARN, "points non relus").size());
    }

    @Test
    public void nothingIsAskedWithoutAnAccount() {
        final Hif hif = new Hif();
        assertFalse(ledger.refresh(hif, null));
        assertFalse(ledger.refresh(hif, ""));
        assertTrue(hif.asked.isEmpty());
    }

    @Test
    public void theRuleOfTheAccountLoggedInIsTheRightsOfHiF() {
        keeper.rights = ada();
        users.putAll(List.of(profile("ada")));
        final CircleRule rule = ledger.rule(users, "ada");
        assertTrue(rule.isResolved());
        assertEquals("free", rule.actualCircle().getIdCircle());
        assertEquals("not the circle's value: the one HiF computed", 4 * HOUR, rule.timeDisplay());
        assertEquals(2, rule.sizeMegabytes());
        assertEquals(4 * HOUR, ledger.timeDisplayOf(users, "ada"));
    }

    @Test
    public void anotherAccountsRuleIsWhatItsProfileSays() {
        keeper.rights = ada();
        final modelUserWs bob = profile("bob");
        bob.setIdCircle("gold");
        bob.setTimeDisplay(24 * HOUR);
        users.putAll(List.of(bob));
        final CircleRule rule = ledger.rule(users, "bob");
        assertEquals("gold", rule.actualCircle().getIdCircle());
        assertEquals(3, rule.lawLevel());
        assertEquals(24 * HOUR, rule.timeDisplay());
        assertEquals("the sending rights only concern the account logged in", 0, rule.sizeMegabytes());
        assertEquals(24 * HOUR, ledger.timeDisplayOf(users, "bob"));
    }

    @Test
    public void anUnknownProfileIsAskedAndNothingIsInvented() {
        final CircleRule rule = ledger.rule(users, "alice");
        assertEquals(List.of("alice"), requested);
        assertFalse(rule.isResolved());
        assertEquals(0, rule.timeDisplay());
        assertEquals(0, ledger.timeDisplayOf(users, "nobody"));
    }

    @Test
    public void anotherAccountLoggingInErasesThePreviousOnesData() {
        assertTrue(AccountState.shouldPurgeOnLogin("alice", "bob"));
        assertFalse("the same account again", AccountState.shouldPurgeOnLogin("alice", "alice"));
        assertFalse("nobody on the device", AccountState.shouldPurgeOnLogin("", "bob"));
        assertFalse(AccountState.shouldPurgeOnLogin(null, "bob"));
        assertFalse("an answer without id proves nothing", AccountState.shouldPurgeOnLogin("alice", ""));
        assertFalse(AccountState.shouldPurgeOnLogin("alice", null));
        assertTrue("the comparison is exact", AccountState.shouldPurgeOnLogin("Alice", "alice"));
    }
}
