package com.projectt48.T7.internal.chat;

import static com.projectt48.T7.chat.Murmur.Signal.NONE;
import static com.projectt48.T7.chat.Murmur.Signal.STOPPED;
import static com.projectt48.T7.chat.Murmur.Signal.TYPING;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;

import com.projectt48.T6.model.modelMessageGroup;
import com.projectt48.T7.chat.Drafts;
import com.projectt48.T7.chat.Murmur;
import com.projectt48.T7.testkit.FakeClock;

import org.junit.Test;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * The draft per group and the typing announcement: the two rules of the input area that are judged without a screen.
 * The draft repeated at each keystroke (FS-01) and the indicator withdrawn too early (FS-02) are pinned there (T8
 * {@code ComposerRulesTest} before phase 2 of HiF T8-VERS-T7.md).
 */
public class MurmurRulesTest {

    private final Drafts drafts = Drafts.create(() -> true, new FakeClock(0), Runnable::run);

    // ------------------------------------------------------------------ brouillons

    @Test
    public void unGroupeSansBrouillonALeBrouillonVide() {
        assertEquals("", drafts.draftOf("g1"));
        assertEquals("", drafts.draftOf(null));
    }

    @Test
    public void leBrouillonEstLeTexteEntierDeLaSaisie() {
        // while typing « abc », the input goes through « a », « ab » then « abc »: the draft is the last one
        drafts.keep("g1", "a", 1);
        drafts.keep("g1", "ab", 2);
        drafts.keep("g1", "abc", 3);
        assertEquals("abc", drafts.draftOf("g1"));
    }

    @Test
    public void chaqueGroupeGardeLeSien() {
        drafts.keep("g1", "bonjour", 1);
        drafts.keep("g2", "salut", 1);
        assertEquals("bonjour", drafts.draftOf("g1"));
        assertEquals("salut", drafts.draftOf("g2"));
    }

    @Test
    public void unGroupeSupprimeOubliePourDeBonSonBrouillon() {
        drafts.keep("g1", "bonjour", 1);
        drafts.keep("g2", "salut", 1);

        drafts.forget("g1");
        drafts.forget(null);
        drafts.forget("inconnu");

        assertEquals("", drafts.draftOf("g1"));
        assertEquals("salut", drafts.draftOf("g2"));
    }

    @Test
    public void unMessageEnvoyeVideLeBrouillonDeSonGroupeSeulement() {
        drafts.keep("g1", "bonjour", 1);
        drafts.keep("g2", "salut", 1);
        drafts.discard("g1");
        assertEquals("", drafts.draftOf("g1"));
        assertEquals("salut", drafts.draftOf("g2"));
    }

    @Test
    public void unTexteAbsentEstUnBrouillonVide() {
        drafts.keep("g1", "a", 1);
        drafts.keep("g1", null, 2);
        assertEquals("", drafts.draftOf("g1"));
    }

    // ------------------------------------------------------------------ annonce de saisie

    // D9 (tests of 2026-11-24): the field decides from its own announcements, not from the lines of the account

    @Test
    public void ecrireSansAnnonceAnnonceQueL_onEcrit() {
        final Murmur presence = Murmur.create(() -> "m1");
        assertEquals(TYPING, presence.next(1, 1_000));
        assertTrue(presence.announced());
    }

    @Test
    public void ecrireApresUneAnnonceRecenteNeRienAnnonce() {
        final Murmur presence = Murmur.create(() -> "m1");
        presence.next(1, 1_000);
        assertEquals(NONE, presence.next(5, 1_000 + Murmur.REFRESH_MS - 1));
    }

    @Test
    public void ecrireLongtempsRepeteLAnnonce() {
        // the line of the members goes away after a minute without news: a long typing announces again
        final Murmur presence = Murmur.create(() -> "m1");
        presence.next(1, 1_000);
        assertEquals(TYPING, presence.next(9, 1_000 + Murmur.REFRESH_MS));
        assertEquals(NONE, presence.next(10, 1_000 + Murmur.REFRESH_MS + 1));
    }

    @Test
    public void viderLaSaisieApresUneAnnonceLaRetire() {
        // no longer waits for the announcement to come back from HiF (it used to need the line shown)
        final Murmur presence = Murmur.create(() -> "m1");
        presence.next(1, 1_000);
        assertEquals(STOPPED, presence.next(0, 1_001));
    }

    @Test
    public void viderLaSaisieSansAnnonceNeRienAnnonce() {
        assertEquals(NONE, Murmur.create(() -> "m1").next(0, 1_000));
    }

    @Test
    public void apresLaFinLaSaisieSuivanteAnnonceDeNouveau() {
        final Murmur presence = Murmur.create(() -> "m1");
        presence.next(1, 1_000);
        presence.reset();
        assertFalse(presence.announced());
        assertEquals(TYPING, presence.next(1, 1_002));
    }

    // ------------------------------------------------------------------ identifier of the message to come

    @Test
    public void l_identifiantDuMessageEstCreeUneFoisPuisGarde() {
        final AtomicInteger counter = new AtomicInteger();
        final Murmur presence = Murmur.create(() -> "id" + counter.incrementAndGet());

        assertEquals("id1", presence.idMessage());
        assertEquals("id1", presence.idMessage());
        assertEquals(1, counter.get());
    }

    @Test
    public void apresReinitialisationLeMessageSuivantAUnAutreIdentifiant() {
        final AtomicInteger counter = new AtomicInteger();
        final Murmur presence = Murmur.create(() -> "id" + counter.incrementAndGet());

        final String first = presence.idMessage();
        presence.reset();

        assertNotEquals(first, presence.idMessage());
    }

    @Test
    public void l_annoncePorteL_identifiantDuGroupeAucunTexteEtLaCleDonnee() {
        // D15: one static id per group, whatever the message to come
        final modelMessageGroup message = Murmur.announcement("g1", "alice", 99L, "cle-presence", null);

        assertEquals("g1", message.getIdGroup());
        assertEquals("g1", message.getIdMessage());
        assertEquals("alice", message.getIdUser());
        assertEquals(99L, message.getDate());
        assertNull(message.getMessage());
        assertEquals("cle-presence", message.getKeyMessage());
        assertTrue("no draft: the drafts are not shared", message.getUpdates().isEmpty());
        assertNull(MurmurWire.draftOf(message));
    }

    @Test
    public void l_annoncePorteLeBrouillonCommeSaSeuleModification() {
        final modelMessageGroup message = Murmur.announcement("g1", "alice", 99L, "cle", "bonjour");
        assertEquals(1, message.getUpdates().size());
        assertEquals("bonjour", MurmurWire.draftOf(message));
        assertNull("the text field never carries it", message.getMessage());

        assertEquals("an empty draft erases it everywhere", "",
                MurmurWire.draftOf(Murmur.announcement("g1", "alice", 99L, "cle", "")));
    }
}
