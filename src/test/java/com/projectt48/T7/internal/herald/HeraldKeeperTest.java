package com.projectt48.T7.internal.herald;

import com.projectt48.T6.enums.enumAlertType;
import com.projectt48.T7.herald.HeraldAlert;
import com.projectt48.T7.herald.HeraldInbox;
import com.projectt48.T7.host.Journal;
import com.projectt48.T7.host.Store;
import org.jspecify.annotations.Nullable;

import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import com.projectt48.T7.chat.TempleKey;

/**
 * The inbox of the Herald with a store played by the test; everything on the caller (T8 {@code AlertInboxTest} before
 * phase 2 of HiF T8-VERS-T7.md).
 */
public class HeraldKeeperTest {

    private static final long NOW = 1_800_000_000_000L;
    private static final long DAY = TimeUnit.DAYS.toMillis(1);

    /** The store's entry, JSON like the real one: nothing shared between a reading and the next. */
    private @Nullable String file;
    private int changes;
    private HeraldInbox inbox;

    @Before
    public void build() {
        file = null;
        changes = 0;
        inbox = HeraldInbox.create(new Store() {
            @Override
            public @Nullable String read(String key) {
                return HeraldInbox.STORE_KEY.equals(key) ? file : null;
            }

            @Override
            public void write(String key, @Nullable String value) {
                if (HeraldInbox.STORE_KEY.equals(key)) file = value;
            }

            @Override
            public Set<String> keys() {
                return file == null ? Set.of() : Set.of(HeraldInbox.STORE_KEY);
            }
        }, Journal.SILENT, Runnable::run, Runnable::run);
        inbox.addListener(() -> changes++);
    }

    private static HeraldAlert alert(String id, enumAlertType type, long at) {
        return new HeraldAlert(id, type.name(), at, "{}", false, null);
    }

    @Test
    public void anAlertIsFiledOnceWhetherItComesLiveOrFromTheHistory() {
        inbox.add(alert("a1", enumAlertType.eventReminder, NOW - 1000), NOW);
        inbox.merge(List.of(alert("a1", enumAlertType.eventReminder, NOW - 1000),
                alert("a2", enumAlertType.eventReminder, NOW - 500)), 30, NOW);
        inbox.add(alert("a2", enumAlertType.eventReminder, NOW - 500), NOW);

        assertEquals(2, inbox.alerts(enumAlertType.eventReminder).size());
        assertEquals(2, inbox.unread());
    }

    @Test
    public void aPageAppearsWithTheFirstAlertOfItsKindInTheCatalogueOrder() {
        assertTrue(inbox.pages().isEmpty());
        inbox.add(alert("m", enumAlertType.maintenance, NOW), NOW);
        assertEquals(List.of(enumAlertType.maintenance), inbox.pages());
        inbox.add(alert("r", enumAlertType.eventRequest, NOW), NOW);
        assertEquals(List.of(enumAlertType.eventRequest, enumAlertType.maintenance), inbox.pages());
        assertEquals(2, changes);
    }

    @Test
    public void theTechnicalKindsGetNoPage() {
        inbox.add(alert("c", enumAlertType.circleChange, NOW), NOW);
        inbox.add(alert("r", enumAlertType.rightsChange, NOW), NOW);
        assertTrue(inbox.pages().isEmpty());
        assertNull(file);
        assertEquals(0, changes);
    }

    @Test
    public void aPageListsNewestFirstAndOpeningItMarksOnlyItsAlertsRead() {
        inbox.add(alert("old", enumAlertType.eventRequest, NOW - 2000), NOW);
        inbox.add(alert("new", enumAlertType.eventRequest, NOW - 1000), NOW);
        inbox.add(alert("m", enumAlertType.maintenance, NOW - 1500), NOW);

        final List<HeraldAlert> requests = inbox.alerts(enumAlertType.eventRequest);
        assertEquals("new", requests.get(0).id());
        assertEquals("old", requests.get(1).id());
        assertEquals(2, inbox.unread(enumAlertType.eventRequest));

        inbox.markRead(enumAlertType.eventRequest.name());
        assertEquals(0, inbox.unread(enumAlertType.eventRequest));
        assertEquals(1, inbox.unread(enumAlertType.maintenance));
        assertEquals(1, inbox.unread());
        // the alert the screen held is not changed under it
        assertFalse(requests.get(0).read());
        assertTrue(inbox.alerts(enumAlertType.eventRequest).get(0).read());
    }

    @Test
    public void markingAPageWithNothingUnreadWritesNothing() {
        inbox.add(alert("m", enumAlertType.maintenance, NOW), NOW);
        inbox.markRead(enumAlertType.maintenance.name());
        final String written = file;
        final int before = changes;
        inbox.markRead(enumAlertType.maintenance.name());
        assertEquals(written, file);
        assertEquals(before, changes);
    }

    @Test
    public void theDaysHiFKeepsAreTakenAndOlderAlertsLeave() {
        inbox.add(alert("old", enumAlertType.eventReminder, NOW - 10 * DAY), NOW);
        assertEquals(HeraldInbox.DEFAULT_KEEP_DAYS, inbox.keepDays());

        inbox.merge(List.of(alert("recent", enumAlertType.eventReminder, NOW - DAY)), 7, NOW);

        assertEquals(7, inbox.keepDays());
        final List<HeraldAlert> left = inbox.alerts(enumAlertType.eventReminder);
        assertEquals(1, left.size());
        assertEquals("recent", left.get(0).id());
    }

    @Test
    public void aKindKeepsItsMostRecentAlertsOnly() {
        final List<HeraldAlert> many = new ArrayList<>();
        for (int i = 0; i < HeraldInbox.MAX_PER_KIND + 5; i++) {
            many.add(alert("r" + i, enumAlertType.eventReminder, NOW - DAY + i));
        }
        inbox.merge(many, 30, NOW);
        inbox.add(alert("m", enumAlertType.maintenance, NOW - 2 * DAY), NOW);

        final List<HeraldAlert> reminders = inbox.alerts(enumAlertType.eventReminder);
        assertEquals(HeraldInbox.MAX_PER_KIND, reminders.size());
        assertEquals("r" + (HeraldInbox.MAX_PER_KIND + 4), reminders.get(0).id());
        // another kind is not pushed out by them
        assertEquals(1, inbox.alerts(enumAlertType.maintenance).size());
    }

    @Test
    public void clearingAPageRemovesItButHiFIsNotAskedForItsAlertsAgain() {
        inbox.add(alert("r", enumAlertType.eventRequest, NOW - 1000), NOW);
        inbox.add(alert("m", enumAlertType.maintenance, NOW - 3000), NOW);

        inbox.clear(enumAlertType.eventRequest.name());

        assertEquals(List.of(enumAlertType.maintenance), inbox.pages());
        final long[] after = {-1};
        inbox.since(from -> after[0] = from);
        // from the most recent alert ever filed (less a millisecond: two alerts may share it), not the oldest left
        assertEquals(NOW - 1001, after[0]);
    }

    @Test
    public void aPageTakingBackItsHistoryFilesOlderAlertsInTheirPlace() {
        inbox.add(alert("recent", enumAlertType.eventReminder, NOW - 1000), NOW);
        // the page was off: HiF kept two more, older ones
        inbox.merge(List.of(alert("older", enumAlertType.eventReminder, NOW - 5000),
                alert("recent", enumAlertType.eventReminder, NOW - 1000),
                alert("middle", enumAlertType.eventReminder, NOW - 3000)), 30, NOW);

        final List<HeraldAlert> reminders = inbox.alerts(enumAlertType.eventReminder);
        assertEquals(List.of("recent", "middle", "older"), reminders.stream().map(HeraldAlert::id).toList());
        final long[] after = {-1};
        inbox.since(from -> after[0] = from);
        assertEquals(NOW - 1001, after[0]);
    }

    @Test
    public void whatAClearedPageHeldNeverComesBackButItsNextAlertsDo() {
        inbox.add(alert("r1", enumAlertType.eventReminder, NOW - 2000), NOW);
        inbox.add(alert("m", enumAlertType.maintenance, NOW - 2500), NOW);
        inbox.clear(enumAlertType.eventReminder.name());

        // the page comes back on and takes back the whole history HiF keeps
        inbox.merge(List.of(alert("r0", enumAlertType.eventReminder, NOW - 3000),
                alert("r1", enumAlertType.eventReminder, NOW - 2000),
                alert("r2", enumAlertType.eventReminder, NOW - 500)), 30, NOW);
        inbox.add(alert("r3", enumAlertType.eventReminder, NOW - 100), NOW);

        assertEquals(List.of("r3", "r2"), inbox.alerts(enumAlertType.eventReminder).stream()
                .map(HeraldAlert::id).toList());
        // another page is not touched by it
        assertEquals(1, inbox.alerts(enumAlertType.maintenance).size());
        // and the mark outlives the file being read again
        inbox.refresh();
        inbox.merge(List.of(alert("r1", enumAlertType.eventReminder, NOW - 2000)), 30, NOW);
        assertEquals(2, inbox.alerts(enumAlertType.eventReminder).size());
    }

    @Test
    public void anEmptySectionAsksForEverythingKept() {
        final long[] after = {-1};
        inbox.since(from -> after[0] = from);
        assertEquals(0, after[0]);
    }

    @Test
    public void aFileOfAnotherVersionLosesOnlyItsIncompleteEntries() {
        file = "{\"keepDays\":0,\"alerts\":[{\"id\":\"ok\",\"type\":\"maintenance\",\"at\":" + NOW + ",\"body\":\"{}\"},"
                + "{\"type\":\"maintenance\",\"at\":" + NOW + "},null]}";
        inbox.refresh();
        assertEquals(1, inbox.alerts(enumAlertType.maintenance).size());
        assertEquals(HeraldInbox.DEFAULT_KEEP_DAYS, inbox.keepDays());
    }

    @Test
    public void theAlertsOfAnInstanceAreKeptApartAndNeverMoveTheMainServersHistory() {
        final String b = "https://B.exemple.org/";
        inbox.add(alert("a1", enumAlertType.eventReminder, NOW - 5000), NOW);
        // the same id from another instance is another alert
        inbox.add(new HeraldAlert(TempleKey.of(b, "a1"), "eventReminder", NOW - 1000, "{}",
                false, b), NOW);
        assertEquals(2, inbox.alerts(enumAlertType.eventReminder).size());
        assertEquals("https://b.exemple.org", inbox.alerts(enumAlertType.eventReminder).get(0).server());

        final long[] after = {-1};
        inbox.since(from -> after[0] = from);
        assertEquals("the main server asks from its own last alert", NOW - 5000 - 1, after[0]);
        inbox.since("https://b.exemple.org", from -> after[0] = from);
        assertEquals(NOW - 1000 - 1, after[0]);
        inbox.since("https://c.exemple.org", from -> after[0] = from);
        assertEquals("an instance without alert asks for everything HiF keeps", 0, after[0]);

        // read and filed again, the instance's alert keeps where it came from
        inbox.markRead(enumAlertType.eventReminder.name());
        inbox.refresh();
        assertEquals("https://b.exemple.org", inbox.alerts(enumAlertType.eventReminder).get(0).server());
        assertTrue(inbox.alerts(enumAlertType.eventReminder).get(0).read());
    }

    @Test
    public void theStoredFormKeepsTheFieldNamesOfBefore() {
        // as T8 wrote it before phase 2 ({@code AlertInbox.Content})
        file = "{\"keepDays\":7,\"latestFiled\":" + (NOW - 100) + ",\"clearedUpTo\":{\"eventRequest\":" + (NOW - 50)
                + "},\"alerts\":[{\"id\":\"https://b.exemple.org|x\",\"type\":\"maintenance\",\"at\":" + (NOW - 10)
                + ",\"body\":\"{}\",\"read\":true,\"server\":\"https://b.exemple.org\"}]}";
        inbox.refresh();

        assertEquals(7, inbox.keepDays());
        final HeraldAlert kept = inbox.alerts(enumAlertType.maintenance).get(0);
        assertTrue(kept.read());
        assertEquals("https://b.exemple.org", kept.server());
        final long[] after = {-1};
        inbox.since(from -> after[0] = from);
        assertEquals("the Sanctuary's mark", NOW - 101, after[0]);
        inbox.add(alert("r", enumAlertType.eventRequest, NOW - 60), NOW);
        assertTrue("the cleared page's mark holds", inbox.alerts(enumAlertType.eventRequest).isEmpty());

        inbox.add(alert("m", enumAlertType.maintenance, NOW - 5), NOW);
        for (String field : List.of("\"keepDays\"", "\"latestFiled\"", "\"clearedUpTo\"", "\"alerts\"", "\"id\"",
                "\"type\"", "\"at\"", "\"body\"", "\"read\"", "\"server\"")) {
            assertTrue(field + " in " + file, file != null && file.contains(field));
        }
    }
}
