/*
 *
 */
package com.projectt48.T7.api;

import com.projectt48.T7.part.fakeServer;
import com.projectt48.T7.records.identityEntry;
import com.projectt48.T7.records.identityHeld;
import com.projectt48.T7.records.result;
import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * {@code identity} : les routes appelées, leurs paramètres, et la lecture des réponses. Le réseau est un faux et le
 * chiffrement de la charge est neutralisé ({@link fakeServer#transport}).
 */
public class identityTest {

    @Test
    public void heldReadsTheSignedDocumentsAsTheyAre() {
        final fakeServer server = new fakeServer().answer("identityDocuments", fakeServer.ok(
                "\"Identity\":[{\"id\":\"hif1abc\",\"version\":0,\"card\":\"c.a.rd\",\"copy\":\"co.p.y\","
                        + "\"chain\":[\"bi.r.th\"],\"keys\":[]}]"));
        final fakeServer.memory session = new fakeServer.memory("tok", null);
        final result<identityHeld> held = new identity(server.transport(session), session).held();
        assertTrue(held.successful());
        assertEquals(new identityHeld("hif1abc", 0, "c.a.rd", "co.p.y", List.of("bi.r.th"), List.of()), held.value());
        assertEquals("tok", server.requests.get(0).token());
    }

    @Test
    public void ticketSendsTheSecondaryAndReturnsTheBundle() {
        final fakeServer server = new fakeServer()
                .answer("identityTicket", fakeServer.ok("\"Ticket\":[{\"aud\":\"https://b.hif.test\",\"bundle\":[\"b\",\"c\",\"t\"]}]"))
                .answer("identityTicket", fakeServer.refused("self"));
        final fakeServer.memory session = new fakeServer.memory("tok", null);
        final identity identity = new identity(server.transport(session), session);
        final result<List<String>> bundle = identity.ticket("https://b.hif.test");
        assertEquals(List.of("b", "c", "t"), bundle.value());
        assertEquals("https://b.hif.test", server.requests.get(0).form().get("aud"));
        assertEquals("self", identity.ticket("https://a.hif.test").reason());
    }

    @Test
    public void enterStoresTheSessionOfTheSecondaryAndNoRenewal() {
        final fakeServer server = new fakeServer().answer("identityEnter", fakeServer.ok(
                "\"Session\":[{\"token\":\"tB\",\"idUser\":\"hif1abc\",\"version\":2,\"circle\":\"c3\","
                        + "\"master\":\"https://a.hif.test\",\"online\":true,\"unverified\":false}]"));
        final fakeServer.memory session = new fakeServer.memory(null, "ancien");
        final result<identityEntry> entry = new identity(server.transport(session), session).enter(List.of("b", "c", "t"));
        assertTrue(entry.successful());
        assertEquals(new identityEntry("hif1abc", 2, "c3", "https://a.hif.test", true, false), entry.value());
        assertEquals("tB", session.token);
        assertNull(session.renewal);
        assertEquals("[\"b\",\"c\",\"t\"]", server.requests.get(0).form().get("bundle"));
    }

    @Test
    public void aRefusedEntryKeepsItsStableReason() {
        final fakeServer server = new fakeServer().answer("identityEnter", fakeServer.refused("entryRefused:REPLAYED"));
        final fakeServer.memory session = new fakeServer.memory(null, null);
        final result<identityEntry> entry = new identity(server.transport(session), session).enter(List.of("x"));
        assertFalse(entry.successful());
        assertEquals("REPLAYED", identity.refusalReason(entry.reason()));
        assertNull(identity.refusalReason("selfMaster"));
        assertNull(session.token);
    }
}
