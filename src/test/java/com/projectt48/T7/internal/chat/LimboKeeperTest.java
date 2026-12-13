package com.projectt48.T7.internal.chat;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import com.projectt48.T7.chat.Limbo;
import com.projectt48.T7.chat.LimboText;
import com.projectt48.T7.host.Journal;
import com.projectt48.T7.host.Store;
import org.jspecify.annotations.Nullable;

import org.junit.Before;
import org.junit.Test;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * Limbo with a store, HiF and a stream played by the test; everything runs on the caller (T8 {@code OutboxTest}
 * before phase 2).
 */
public class LimboKeeperTest {

    private static final Gson GSON = new Gson();

    /** The host's store, which can refuse to write. */
    private final class FileStore implements Store {
        final Map<String, String> values = new HashMap<>();

        @Override
        public @Nullable String read(String key) {
            return values.get(key);
        }

        @Override
        public void write(String key, @Nullable String value) {
            if (!writable) return;
            if (value == null) values.remove(key);
            else values.put(key, value);
        }

        @Override
        public Set<String> keys() {
            return values.keySet();
        }
    }

    private final FileStore store = new FileStore();
    private final List<String> recorded = new ArrayList<>();
    private final List<String> relayed = new ArrayList<>();
    private final List<String> refused = new ArrayList<>();
    /** HiF's next answers; recorded when empty. */
    private final Deque<Limbo.Answer> answers = new ArrayDeque<>();
    private String user = "alice";
    private boolean writable = true;
    private Limbo outbox;

    /** The queue as the store holds it, {@code null} without an entry. */
    private @Nullable List<LimboFile> file() {
        final String json = store.read(Limbo.STORE_KEY);
        return json == null ? null : GSON.fromJson(json, new TypeToken<List<LimboFile>>() {
        }.getType());
    }

    @Before
    public void build() {
        outbox = Limbo.create(store, Journal.SILENT, text -> {
            recorded.add(text.idMessage());
            final Limbo.Answer answer = answers.poll();
            return answer != null ? answer : new Limbo.Answer(true, null);
        }, text -> relayed.add(text.idMessage()), () -> user, Runnable::run, Runnable::run);
        outbox.addListener(new Limbo.Listener() {
            @Override
            public void onLimboChanged() {
            }

            @Override
            public void onRefused(String idGroup, @Nullable String reason) {
                refused.add(idGroup + ":" + reason);
            }
        });
    }

    private static LimboText text(String idGroup, String idMessage, boolean relayed) {
        return new LimboText(idGroup, "alice", idMessage, "texte " + idMessage, 1000L, relayed);
    }

    @Test
    public void aTextCardWaitsWithItsFormAndAnOldQueueReadsAsClassic() {
        final List<com.projectt48.T6.model.format.modelMessageFormat> sentForms = new ArrayList<>();
        final Limbo cards = Limbo.create(store, Journal.SILENT, text -> {
            sentForms.add(text.format());
            return sentForms.size() == 1 ? new Limbo.Answer(false, "network") : new Limbo.Answer(true, null);
        }, text -> true, () -> user, Runnable::run, Runnable::run);
        final com.projectt48.T6.model.format.modelMessageFormat card = new com.projectt48.T6.model.format.modelMessageFormat(
                com.projectt48.T6.model.format.enumMessageFormat.textCard,
                new com.projectt48.T6.model.format.modelTextCard("Salut", "plain", "center"), null, null, false, 1);
        cards.send(new LimboText("g1", "alice", "m1", "Salut", 1000L, true, card));
        assertEquals("Salut", file().get(0).format.card().text());
        cards.flushAll();
        assertEquals(2, sentForms.size());
        assertEquals(card, sentForms.get(1));

        store.write(Limbo.STORE_KEY, "[{\"idGroup\":\"g1\",\"idUser\":\"alice\",\"idMessage\":\"m2\","
                + "\"text\":\"vieux\",\"date\":5,\"relayed\":true}]");
        assertNull(file().get(0).text().format());
    }

    @Test
    public void aTextRecordedAtOnceLeavesNothingBehind() {
        outbox.send(text("g1", "m1", true));
        assertEquals(Arrays.asList("m1"), recorded);
        assertNull(file());
        assertEquals(0, outbox.pending("g1"));
        // already relayed when written: not relayed twice
        assertTrue(relayed.isEmpty());
    }

    @Test
    public void aCutKeepsTheTextAndTheNextOccasionSendsItThenRelaysIt() {
        answers.add(new Limbo.Answer(false, "network"));
        outbox.send(text("g1", "m1", false));
        assertEquals(1, file().size());
        assertEquals(1, outbox.pending("g1"));
        assertEquals(Arrays.asList("texte m1"), outbox.pendingWords("g1"));

        outbox.flushAll();
        assertEquals(Arrays.asList("m1", "m1"), recorded);
        assertNull(file());
        assertEquals(Arrays.asList("m1"), relayed);
    }

    @Test
    public void aGroupsTextsLeaveInOrderAndTheFirstThatWaitsStopsItsGroupOnly() {
        answers.add(new Limbo.Answer(false, "network"));
        outbox.send(text("g1", "m1", false));
        // m2 is written after m1: m1 is sent first again, and waits again, so m2 is not sent before it
        answers.add(new Limbo.Answer(false, "network"));
        outbox.send(text("g1", "m2", false));
        assertEquals(Arrays.asList("m1", "m1"), recorded);
        assertEquals(2, outbox.pending("g1"));

        // another group is not held back by g1
        answers.add(new Limbo.Answer(false, "network"));
        outbox.send(text("g2", "m3", false));
        assertEquals(Arrays.asList("m1", "m1", "m3"), recorded);

        recorded.clear();
        outbox.flushAll();
        assertEquals(Arrays.asList("m1", "m2", "m3"), recorded);
        assertEquals(Arrays.asList("m1", "m2", "m3"), relayed);
        assertNull(file());
    }

    @Test
    public void aRefusedTextIsDroppedAndSaidAndTheNextOneStillLeaves() {
        answers.add(new Limbo.Answer(false, "network"));
        outbox.send(text("g1", "m1", false));
        answers.add(new Limbo.Answer(false, "network"));
        outbox.send(text("g1", "m2", false));

        recorded.clear();
        answers.add(new Limbo.Answer(false, "access"));
        outbox.retry("g1");
        assertEquals(Arrays.asList("m1", "m2"), recorded);
        assertEquals(Arrays.asList("g1:access"), refused);
        // a refused text is not relayed
        assertEquals(Arrays.asList("m2"), relayed);
        assertNull(file());
    }

    @Test
    public void givingUpEmptiesTheGroupOnly() {
        answers.add(new Limbo.Answer(false, "network"));
        outbox.send(text("g1", "m1", false));
        answers.add(new Limbo.Answer(false, "network"));
        outbox.send(text("g2", "m2", false));
        outbox.discard("g1");
        assertEquals(0, outbox.pending("g1"));
        assertEquals(1, outbox.pending("g2"));
    }

    @Test
    public void anotherAccountsTextsAreNeitherCountedNorSent() {
        answers.add(new Limbo.Answer(false, "network"));
        outbox.send(text("g1", "m1", false));
        user = "bob";
        assertEquals(0, outbox.pending("g1"));
        recorded.clear();
        outbox.flushAll();
        assertTrue(recorded.isEmpty());

        // bob writes in g1: alice's text is dropped from the file, never sent with bob's session
        outbox.send(new LimboText("g1", "bob", "m2", "texte", 2000L, true));
        assertEquals(Arrays.asList("m2"), recorded);
        assertNull(file());
    }

    @Test
    public void nobodyLoggedInSendsNothing() {
        answers.add(new Limbo.Answer(false, "network"));
        outbox.send(text("g1", "m1", false));
        user = null;
        recorded.clear();
        outbox.flushAll();
        outbox.retry("g1");
        assertTrue(recorded.isEmpty());
        assertEquals(0, outbox.pending("g1"));
    }

    @Test
    public void aFileThatCannotBeWrittenDoesNotSendTheSameTextTwiceInOneRound() {
        answers.add(new Limbo.Answer(false, "network"));
        outbox.send(text("g1", "m1", false));
        writable = false;
        recorded.clear();
        outbox.flushAll();
        assertEquals(Arrays.asList("m1"), recorded);
    }

    @Test
    public void theSameTextIsNotKeptTwice() {
        answers.add(new Limbo.Answer(false, "network"));
        outbox.send(text("g1", "m1", false));
        answers.add(new Limbo.Answer(false, "network"));
        answers.add(new Limbo.Answer(false, "network"));
        outbox.send(text("g1", "m1", false));
        assertEquals(1, file().size());
    }

    @Test
    public void anIncompleteEntryOfTheFileIsLeftOut() {
        store.values.put(Limbo.STORE_KEY, "[null," + GSON.toJson(LimboFile.of(text("g1", "m1", false))) + "]");
        outbox.refresh();
        assertEquals(1, outbox.pending("g1"));
    }

    /** A queue written by T8 before the move (its {@code PendingText}) reads the same: nothing is lost on update. */
    @Test
    public void aQueueWrittenBeforeTheMoveReadsTheSame() {
        store.values.put(Limbo.STORE_KEY, "[{\"idGroup\":\"g1\",\"idUser\":\"alice\",\"idMessage\":\"m1\","
                + "\"text\":\"bonjour\",\"date\":1000,\"relayed\":false}]");
        outbox.refresh();
        assertEquals(1, outbox.pending("g1"));
        assertEquals(Arrays.asList("bonjour"), outbox.pendingWords("g1"));
    }

    @Test
    public void theStoredFormKeepsTheFieldNamesOfBefore() {
        answers.add(new Limbo.Answer(false, "network"));
        outbox.send(text("g1", "m1", false));
        final String json = store.read(Limbo.STORE_KEY);
        for (String field : new String[]{"\"idGroup\"", "\"idUser\"", "\"idMessage\"", "\"text\"", "\"date\"",
                "\"relayed\""}) {
            assertTrue(field + " in " + json, json.contains(field));
        }
    }
}
