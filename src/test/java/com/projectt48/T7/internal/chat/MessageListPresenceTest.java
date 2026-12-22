package com.projectt48.T7.internal.chat;

import static com.projectt48.T7.internal.chat.MessageRows.changed;
import static com.projectt48.T7.internal.chat.MessageRows.changes;
import static com.projectt48.T7.internal.chat.MessageRows.ids;
import static com.projectt48.T7.internal.chat.MessageRows.inserted;
import static com.projectt48.T7.internal.chat.MessageRows.list;
import static com.projectt48.T7.internal.chat.MessageRows.message;
import static com.projectt48.T7.internal.chat.MessageRows.stopped;
import static com.projectt48.T7.internal.chat.MessageRows.text;
import static com.projectt48.T7.internal.chat.MessageRows.typing;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.projectt48.T6.model.modelMessageGroup;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;
import com.projectt48.T7.chat.MurmurBoard;
import com.projectt48.T7.chat.MessageChange;
import com.projectt48.T7.chat.MessageList;

/**
 * What enters the list from a message that arrived by the stream. « Il écrit » no longer enters it (defect D15 of the tests of
 * 2026-11-25): its frames go to {@link MurmurBoard}, and the message that follows a typing is a row like any other.
 *
 * <p>T8 {@code MessageListModelPresenceTest} before phase 2 of HiF T8-VERS-T7.md.
 */
public class MessageListPresenceTest {

    @Test
    public void unMessageSAjouteALaFin() {
        final List<modelMessageGroup> list = list(text("m1", "ana"));

        final List<MessageChange> result = MessageList.insert(list, text("m2", "bob"), false);

        assertEquals(Arrays.asList("m1", "m2"), ids(list));
        assertEquals(changes(inserted(1)), result);
    }

    @Test
    public void unMessageEnOrdreInverseSAjouteEnTeteEtRedessineLaLigneQuiLeSuit() {
        final List<modelMessageGroup> list = list(text("m1", "ana"), text("m2", "ana"));

        final List<MessageChange> result = MessageList.insert(list, text("m0", "bob"), true);

        assertEquals(Arrays.asList("m0", "m1", "m2"), ids(list));
        // it is the neighbouring row that depends on the new message, not the row that has just arrived (AD-63)
        assertEquals(changes(inserted(0), changed(1)), result);
    }

    @Test
    public void unMessageEnOrdreInverseDansUneListeVideNAnnonceQueSonInsertion() {
        final List<modelMessageGroup> list = list();

        assertEquals(changes(inserted(0)), MessageList.insert(list, text("m0", "bob"), true));
    }

    @Test
    public void unMessageSansEtiquetteSAjoute() {
        final List<modelMessageGroup> list = list(text("m0", "ana"));

        final List<MessageChange> result = MessageList.insert(list, message("m1", "ana", null), false);

        assertEquals(Arrays.asList("m0", "m1"), ids(list));
        assertEquals(changes(inserted(1)), result);
    }

    @Test
    public void uneAnnonceDeSaisieNEntreJamaisDansLaListe() {
        final List<modelMessageGroup> list = list(text("m1", "ana"));

        assertTrue(MessageList.insert(list, typing("g1", "bob"), false).isEmpty());
        assertTrue(MessageList.insert(list, typing("g1", "bob"), true).isEmpty());

        assertEquals(Arrays.asList("m1"), ids(list));
    }

    @Test
    public void uneFinDeSaisieNeRetireNiNAjouteRien() {
        final List<modelMessageGroup> list = list(text("m1", "ana"), text("g1", "bob"));

        assertTrue(MessageList.insert(list, stopped("g1", "bob"), false).isEmpty());

        assertEquals(Arrays.asList("m1", "g1"), ids(list));
    }

    @Test
    public void leMessageQuiSuitUneSaisieSAjouteCommeLesAutres() {
        // the announcement carried the id of the group (D15): its message never replaces anything
        final List<modelMessageGroup> list = list(text("m1", "ana"));
        MessageList.insert(list, typing("g1", "bob"), false);

        final List<MessageChange> result = MessageList.insert(list, text("m2", "bob"), false);

        assertEquals(Arrays.asList("m1", "m2"), ids(list));
        assertEquals(changes(inserted(1)), result);
    }

    @Test
    public void unMessageDejaAfficheNeRevientPas() {
        // the server's echo, or the stream sending again after a reconnection
        final List<modelMessageGroup> list = list(text("m1", "ana"));

        final List<MessageChange> result = MessageList.insert(list, text("m1", "ana"), false);

        assertEquals(1, list.size());
        assertTrue(result.isEmpty());
    }

    @Test
    public void unMessageSansIdentifiantEntreToujours() {
        final List<modelMessageGroup> list = list(text(null, "ana"));

        final List<MessageChange> result = MessageList.insert(list, text(null, "ana"), false);

        assertEquals(2, list.size());
        assertEquals(changes(inserted(1)), result);
    }

    @Test
    public void laLigneDAttenteNEmpecheRienEtResteEnTete() {
        final List<modelMessageGroup> list = list(null, text("m1", "ana"));

        final List<MessageChange> result = MessageList.insert(list, text("m2", "bob"), false);

        assertEquals(Arrays.asList(null, "m1", "m2"), ids(list));
        assertEquals(changes(inserted(2)), result);
    }
}
