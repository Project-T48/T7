package com.projectt48.T7.internal.vigil;

import com.projectt48.T6.model.mesh.modelMeshMessage;
import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/** The edits of Vigil texts (owner, 2026-12-13: « Modifier + historique »). */
public class VigilEditsTest {

    private static modelMeshMessage text(String author, long seq, String body, long iat) {
        return new modelMeshMessage("g", author, seq, modelMeshMessage.TEXT, body, iat);
    }

    private static modelMeshMessage edit(String author, long seq, long target, String body, long iat) {
        return new modelMeshMessage("g", author, seq, VigilEdits.KIND, VigilEdits.body(target, body), iat);
    }

    private static List<String> bodies(List<modelMeshMessage> messages) {
        return messages.stream().map(modelMeshMessage::body).toList();
    }

    @Test
    public void aTextReadsAsItsAuthorLastChangedItAtItsOwnPlace() {
        final List<modelMeshMessage> timeline = List.of(text("bob", 1, "un", 10), text("ana", 1, "deux", 20),
                edit("bob", 2, 1, "un bis", 30), edit("bob", 3, 1, "un ter", 25), text("bob", 4, "trois", 40));
        final List<modelMeshMessage> texts = VigilEdits.current(timeline);
        assertEquals(List.of("un ter", "deux", "trois"), bodies(texts));
        assertEquals("the text keeps its date", 10, texts.get(0).iat());
    }

    @Test
    public void anEditChangesOnlyATextOfItsOwnAuthor() {
        // ana's edit names number 1: ana's own first message, which is not a text here; bob's text is untouched
        final List<modelMeshMessage> timeline = List.of(text("bob", 1, "un", 10), edit("ana", 2, 1, "pirate", 20));
        assertEquals(List.of("un"), bodies(VigilEdits.current(timeline)));
        assertEquals(1, VigilEdits.history(timeline, "bob", 1).size());
    }

    @Test
    public void theHistoryShowsEveryVersionInTheOrderTheyWereMade() {
        final List<modelMeshMessage> timeline = List.of(text("bob", 1, "un", 10), edit("bob", 3, 1, "un ter", 25),
                edit("bob", 2, 1, "un bis", 30));
        final List<modelMeshMessage> history = VigilEdits.history(timeline, "bob", 1);
        assertEquals(List.of("un", "un bis", "un ter"), bodies(history));
        assertEquals(30, history.get(1).iat());
        assertTrue(VigilEdits.history(timeline, "bob", 9).isEmpty());
    }

    @Test
    public void anUnreadableOrImpossibleEditIsNone() {
        assertNull(VigilEdits.read("pas du json"));
        assertNull(VigilEdits.read("{\"seq\":0,\"text\":\"x\"}"));
        assertNull(VigilEdits.read("{\"seq\":1,\"text\":\"\"}"));
        final List<modelMeshMessage> timeline = List.of(text("bob", 1, "un", 10), edit("bob", 1, 1, "même", 20));
        assertEquals(List.of("un"), bodies(VigilEdits.current(timeline)));
    }
}
