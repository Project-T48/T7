package com.projectt48.T7.internal.chat;

import static com.projectt48.T7.internal.chat.MessageRows.changed;
import static com.projectt48.T7.internal.chat.MessageRows.changes;
import static com.projectt48.T7.internal.chat.MessageRows.ids;
import static com.projectt48.T7.internal.chat.MessageRows.inserted;
import static com.projectt48.T7.internal.chat.MessageRows.list;
import static com.projectt48.T7.internal.chat.MessageRows.text;
import static com.projectt48.T7.internal.chat.MessageRows.waitRowRemoved;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import com.projectt48.T6.model.modelMessageGroup;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import com.projectt48.T7.chat.MessageChange;
import com.projectt48.T7.chat.MessageList;

/**
 * La liste des messages d'un groupe, hors présence d'appel (voir {@link MessageListPresenceTest}) : les
 * messages chargés, l'expiration, la ligne d'attente d'un rechargement et les lectures.
 *
 * <p>T8 {@code MessageListModelTest} before phase 2 of HiF T8-VERS-T7.md.
 */
public class MessageListTest {

    // ---- addAll ----

    @Test
    public void lHistoriqueRecuDansLeDesordreSAfficheDansLOrdreDesDates() {
        final List<modelMessageGroup> list = list(text("m4", "ana"));
        list.get(0).setDate(4000);
        final modelMessageGroup late = text("m3", "ana");
        late.setDate(3000);
        final modelMessageGroup early = text("m1", "ana");
        early.setDate(1000);
        final modelMessageGroup middle = text("m2", "ana");
        middle.setDate(2000);

        MessageList.addAll(list, list(late, early, middle), true);

        assertEquals(Arrays.asList("m1", "m2", "m3", "m4"), ids(list));
    }

    @Test
    public void lesAnciensMessagesSAjoutentEnTete() {
        final List<modelMessageGroup> list = list(text("m3", "ana"));

        final List<MessageChange> result = MessageList.addAll(
                list, list(text("m1", "ana"), text("m2", "ana")), true);

        assertEquals(Arrays.asList("m1", "m2", "m3"), ids(list));
        assertEquals(changes(inserted(0, 2)), result);
    }

    @Test
    public void lesMessagesChargesSAjoutentALaSuiteSansOrdreInverse() {
        final List<modelMessageGroup> list = list(text("m1", "ana"));

        final List<MessageChange> result = MessageList.addAll(list, list(text("m2", "ana"), text("m3", "ana")), false);

        assertEquals(Arrays.asList("m1", "m2", "m3"), ids(list));
        assertEquals(changes(inserted(1, 2)), result);
    }

    @Test
    public void laLigneDAttenteDisparaitAvecLArriveeDesMessages() {
        final List<modelMessageGroup> list = list(null, text("m3", "ana"));

        final List<MessageChange> result = MessageList.addAll(list, list(text("m2", "ana")), true);

        assertEquals(Arrays.asList("m2", "m3"), ids(list));
        // d'abord l'attente, puis l'insertion calculée sur la liste sans elle
        assertEquals(changes(waitRowRemoved(0), inserted(0)), result);
    }

    @Test
    public void unRechargementSansRienDeNouveauNeRetireQueLAttente() {
        final List<modelMessageGroup> list = list(null, text("m1", "ana"));

        final List<MessageChange> result = MessageList.addAll(list, list(text("m1", "ana")), true);

        assertEquals(Collections.singletonList("m1"), ids(list));
        assertEquals(changes(waitRowRemoved(0)), result);
    }

    @Test
    public void lesMessagesDejaPresentsOuRepetesEntrentUneSeuleFois() {
        final List<modelMessageGroup> list = list(text("m2", "ana"));

        final List<MessageChange> result = MessageList.addAll(
                list, list(text("m1", "ana"), text("m2", "ana"), text("m1", "ana")), true);

        assertEquals(Arrays.asList("m1", "m2"), ids(list));
        assertEquals(changes(inserted(0)), result);
    }

    @Test
    public void lesMessagesSansIdentifiantEntrentEtLesLignesVidesNon() {
        final List<modelMessageGroup> list = list();

        final List<MessageChange> result = MessageList.addAll(
                list, list(text(null, "ana"), null, text(null, "bob")), false);

        assertEquals(2, list.size());
        assertEquals(changes(inserted(0, 2)), result);
    }

    @Test
    public void rienDeNouveauNeDonneAucuneAnnonce() {
        final List<modelMessageGroup> list = list(text("m1", "ana"));

        assertTrue(MessageList.addAll(list, list(text("m1", "ana")), true).isEmpty());
        assertTrue(MessageList.addAll(list, new ArrayList<modelMessageGroup>(), true).isEmpty());
    }

    // ---- markObsolete ----

    @Test
    public void lExpirationMarqueLeMessageEtLeRedessine() {
        final modelMessageGroup old = text("m1", "ana");
        final List<modelMessageGroup> list = list(text("m0", "bob"), old);

        final List<MessageChange> result = MessageList.markObsolete(list, "m1");

        assertTrue(old.isObsolete());
        assertEquals(changes(changed(1)), result);
    }

    @Test
    public void unMessageDejaObsoleteOuInconnuNeChangeRien() {
        final modelMessageGroup old = text("m1", "ana");
        old.setObsolete(true);
        final List<modelMessageGroup> list = list(null, old);

        assertTrue(MessageList.markObsolete(list, "m1").isEmpty());
        assertTrue(MessageList.markObsolete(list, "zz").isEmpty());
        assertTrue(MessageList.markObsolete(list, null).isEmpty());
        // la ligne d'attente reste : l'expiration ne touche pas à un rechargement en cours (AD-61)
        assertNull(list.get(0));
    }

    // ---- ligne d'attente ----

    @Test
    public void laLigneDAttenteSePoseEnTeteUneSeuleFois() {
        final List<modelMessageGroup> list = list(text("m1", "ana"));

        assertEquals(changes(inserted(0)), MessageList.addWaitRow(list));
        assertTrue(MessageList.addWaitRow(list).isEmpty());

        assertEquals(Arrays.asList(null, "m1"), ids(list));
    }

    @Test
    public void laLigneDAttenteSePoseDansUneListeVide() {
        final List<modelMessageGroup> list = list();

        assertEquals(changes(inserted(0)), MessageList.addWaitRow(list));
        assertEquals(1, list.size());
    }

    @Test
    public void lEchecDuChargementRetireLaLigneDAttente() {
        final List<modelMessageGroup> list = list(null, text("m1", "ana"));

        assertEquals(changes(waitRowRemoved(0)), MessageList.removeWaitRow(list));
        assertTrue(MessageList.removeWaitRow(list).isEmpty());
        assertEquals(Collections.singletonList("m1"), ids(list));
    }

    // ---- removeMessage (suppression par l'auteur) ----

    @Test
    public void unMessageSupprimeDisparaitSansRienAsaPlace() {
        final List<modelMessageGroup> list = list(text("m1", "ana"), text("m2", "bob"), text("m3", "ana"));

        final List<MessageChange> result = MessageList.removeMessage(list, "m2");

        assertEquals(Arrays.asList("m1", "m3"), ids(list));
        assertEquals(changes(MessageRows.removed(1)), result);
    }

    @Test
    public void unMessageSupprimeQueLaListeNeContientPasNeChangeRien() {
        // plus ancien que ce qui est chargé, ou groupe jamais ouvert
        final List<modelMessageGroup> list = list(text("m1", "ana"));

        assertTrue(MessageList.removeMessage(list, "zz").isEmpty());
        assertTrue(MessageList.removeMessage(list, null).isEmpty());
        assertTrue(MessageList.removeMessage(new ArrayList<>(), "m1").isEmpty());
        assertEquals(Collections.singletonList("m1"), ids(list));
    }

    @Test
    public void laSuppressionNeTouchePasALaLigneDAttente() {
        final List<modelMessageGroup> list = list(null, text("m1", "ana"), text("m2", "bob"));

        assertTrue(MessageList.removeMessage(list, "m9").isEmpty());
        assertEquals(Arrays.asList(null, "m1", "m2"), ids(list));

        assertEquals(changes(MessageRows.removed(1)), MessageList.removeMessage(list, "m1"));
        assertEquals(Arrays.asList(null, "m2"), ids(list));
    }

    // ---- lectures ----

    @Test
    public void unePositionHorsDeLaListeNeDonneAucunMessage() {
        // la liste raccourcit pendant qu'un autre fil la lit (AD-55)
        final modelMessageGroup first = text("m1", "ana");
        final List<modelMessageGroup> list = list(first);

        assertSame(first, MessageList.itemAt(list, 0));
        assertNull(MessageList.itemAt(list, 1));
        assertNull(MessageList.itemAt(list, -1));
        assertNull(MessageList.itemAt(list((modelMessageGroup) null), 0));
    }

    @Test
    public void unMessageIntrouvableEstALaPositionMoinsUn() {
        // 0 est une position valide : l'ancien code rafraîchissait la première ligne (AD-54)
        final List<modelMessageGroup> list = list(null, text("m1", "ana"), text("m2", "ana"));

        assertEquals(2, MessageList.indexOf(list, "m2"));
        assertEquals(-1, MessageList.indexOf(list, "zz"));
        assertEquals(-1, MessageList.indexOf(list, null));
    }
}
