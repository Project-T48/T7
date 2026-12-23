/*
 *
 */
package com.projectt48.T7.api;

import com.projectt48.T7.internal.net.fakeServer;
import com.projectt48.T7.records.identityEntry;
import com.projectt48.T7.records.identityHeld;
import com.projectt48.T7.records.migrationExport;
import com.projectt48.T7.records.result;
import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * {@code identity}: the routes called, their parameters, and the reading of the answers. The network is a fake and
 * the payload's encryption is neutralised ({@link fakeServer#transport}).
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
        final result<List<String>> bundle = identity.ticket("https://b.hif.test", 2);
        assertEquals(List.of("b", "c", "t"), bundle.value());
        assertEquals("https://b.hif.test", server.requests.get(0).form().get("aud"));
        assertEquals("the major version of the secondary goes with it", "2", server.requests.get(0).form().get("major"));
        assertEquals("self", identity.ticket("https://a.hif.test", 2).reason());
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
    public void anEntryMayAskThePhotoOfThePublicIdentityWhichIsThenNamedThere() {
        // HiF owner, 2026-12-08: the secondary keeps the photo only if its bytes have the digest the master signed
        final String path = "RessourceUser/hif1abc/ressources_Profil/avatar.jpg";
        final fakeServer server = new fakeServer()
                .answer("identityEnter", fakeServer.ok("\"Session\":[{\"token\":\"tB\",\"idUser\":\"hif1abc\",\"version\":2,"
                        + "\"circle\":\"c3\",\"master\":\"https://a.hif.test\",\"online\":true,\"unverified\":false,"
                        + "\"photoWanted\":true}]"))
                .answer("identityPhoto", fakeServer.ok(""))
                .answer("identityPhoto", fakeServer.refused("photoDigest"));
        final fakeServer.memory session = new fakeServer.memory(null, null);
        final identity identity = new identity(server.transport(session), session);
        assertTrue(identity.enter(List.of("b", "c", "t")).value().photoWanted());
        assertTrue(identity.attachPhoto(path).successful());
        assertEquals(path, server.requests.get(1).form().get("photo"));
        assertEquals("tB", server.requests.get(1).token());
        assertEquals("photoDigest", identity.attachPhoto(path).reason());
        assertFalse("nothing to send it with", identity.givePhoto(new java.io.File("absent.jpg"), "image/jpeg").successful());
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

    @Test
    public void theOldMasterGivesTheIdentityFileTheExportWithItsCodeAndTheMove() {
        final fakeServer server = new fakeServer()
                .answer("identityLeave", fakeServer.ok("\"Migration\":[{\"step\":\"identity\",\"documents\":[\"bi.r.th\",\"ca.r.d\"]}]"))
                .answer("identityLeave", fakeServer.ok("\"Migration\":[{\"step\":\"token\",\"documents\":[\"ex.p.ort\"],\"code\":\"K7Q2M9XA\"}]"))
                .answer("identityLeave", fakeServer.ok("\"Migration\":[{\"step\":\"receipt\",\"documents\":[\"mo.v.e\"]}]"));
        final fakeServer.memory session = new fakeServer.memory("tokA", null);
        final identity identity = new identity(server.transport(session), session);

        assertEquals(List.of("bi.r.th", "ca.r.d"), identity.leaveIdentity().value());
        assertEquals("identity", server.requests.get(0).form().get("step"));
        assertEquals("tokA", server.requests.get(0).token());

        assertEquals(new migrationExport(List.of("ex.p.ort"), "K7Q2M9XA"), identity.leave(List.of("to.k.en"), "secret12").value());
        assertEquals("token", server.requests.get(1).form().get("step"));
        assertEquals("[\"to.k.en\"]", server.requests.get(1).form().get("documents"));
        assertEquals("secret12", server.requests.get(1).form().get("password"));

        assertEquals(List.of("mo.v.e"), identity.depart(List.of("re.ce.ipt")).value());
        assertEquals("receipt", server.requests.get(2).form().get("step"));
    }

    @Test
    public void theNewServerGivesTheTokenTheReceiptAndTheId() {
        final fakeServer server = new fakeServer()
                .answer("identityArrive", fakeServer.ok("\"Migration\":[{\"step\":\"identity\",\"documents\":[\"to.k.en\"]}]"))
                .answer("identityArrive", fakeServer.ok("\"Migration\":[{\"step\":\"export\",\"documents\":[\"re.ce.ipt\"]}]"))
                .answer("identityArrive", fakeServer.ok("\"Migration\":[{\"step\":\"move\",\"id\":\"hif1abc\"}]"));
        final fakeServer.memory session = new fakeServer.memory(null, null);
        final identity identity = new identity(server.transport(session), session);

        assertEquals(List.of("to.k.en"), identity.arrive(List.of("bi.r.th")).value());
        assertEquals("false", server.requests.get(0).form().get("acceptExclusion"));
        assertEquals(List.of("re.ce.ipt"), identity.receive(List.of("ex.p.ort"), "K7Q2M9XA", "nouveau12").value());
        assertEquals("export", server.requests.get(1).form().get("step"));
        assertEquals("K7Q2M9XA", server.requests.get(1).form().get("code"));
        assertEquals("nouveau12", server.requests.get(1).form().get("password"));
        assertEquals("hif1abc", identity.complete(List.of("mo.v.e")).value());
        assertEquals("move", server.requests.get(2).form().get("step"));
        // nothing of a session is sent to the new server
        assertNull(server.requests.get(0).token());
    }

    @Test
    public void theRefusalOfAServerThatWouldExcludeTheAccountSaysUntilWhen() {
        assertEquals(1798761600000L, identity.excludedUntil("excluded:1798761600000"));
        assertEquals(0, identity.excludedUntil("excluded:"));
        assertEquals("the plain reason of a refused call", 0, identity.excludedUntil("excluded"));
        assertEquals(0, identity.excludedUntil(null));
    }

    @Test
    public void aMigrationRefusalKeepsItsReasonAndAnAnswerWithoutDocumentsIsUnreadable() {
        final fakeServer server = new fakeServer()
                .answer("identityArrive", fakeServer.refused("documentRefused:EXPIRED"))
                .answer("identityLeave", fakeServer.refused("password"))
                .answer("identityLeave", fakeServer.ok("\"Migration\":[{\"step\":\"token\",\"documents\":[\"ex.p.ort\"]}]"))
                .answer("identityArrive", fakeServer.ok("\"Migration\":[{\"step\":\"move\"}]"));
        final fakeServer.memory session = new fakeServer.memory("tokA", null);
        final identity identity = new identity(server.transport(session), session);
        assertEquals("documentRefused:EXPIRED", identity.arrive(List.of("x")).reason());
        assertEquals("password", identity.leave(List.of("t"), "faux").reason());
        // an export without its code cannot be carried
        assertEquals("unreadable", identity.leave(List.of("t"), "secret12").reason());
        assertEquals("unreadable", identity.complete(List.of("m")).reason());
    }
}
