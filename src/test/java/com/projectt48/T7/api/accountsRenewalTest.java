/*
 *
 */
package com.projectt48.T7.api;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.projectt48.T7.internal.net.fakeServer;
import com.projectt48.T7.records.result;

import org.junit.Test;

/**
 * The renewal token on the accounts side: stored at login, erased on local sign-out, revoked on the server by a
 * separate call, with the tokens given.
 */
public class accountsRenewalTest {

    private static String user(String extra) {
        return "\"User\":[{\"auth\":\"ok\",\"token\":\"t1\",\"model\":\"{}\"" + extra + "}]";
    }

    @Test
    public void laConnexionRangeLeJetonDeRenouvellement() {
        final fakeServer server = new fakeServer().answer("selectUser", fakeServer.ok(user(",\"renewalToken\":\"r1\"")));
        final fakeServer.memory session = new fakeServer.memory(null, null);

        assertTrue(new accounts(server.transport(session), session).login("a@b.c", "pw").successful());

        assertEquals("t1", session.token);
        assertEquals("r1", session.renewal);
    }

    @Test
    public void uneConnexionSansJetonDeRenouvellementEffaceLAncien() {
        // the old one may have come from another account, or from another server
        final fakeServer server = new fakeServer().answer("selectUser", fakeServer.ok(user("")));
        final fakeServer.memory session = new fakeServer.memory(null, "ancien");

        new accounts(server.transport(session), session).login("a@b.c", "pw");

        assertNull(session.renewal);
    }

    @Test
    public void uneConnexionRefuseeNeToucheAucunJeton() {
        final fakeServer server = new fakeServer().answer("selectUser",
                fakeServer.ok("\"User\":[{\"auth\":\"invalid\"}]"));
        final fakeServer.memory session = new fakeServer.memory(null, "r0");

        assertFalse(new accounts(server.transport(session), session).login("a@b.c", "pw").successful());

        assertEquals("r0", session.renewal);
    }

    @Test
    public void laDeconnexionLocaleEffaceSessionEtRenouvellementSansReseau() {
        final fakeServer server = new fakeServer();
        final fakeServer.memory session = new fakeServer.memory("t1", "r1");
        session.device = "d1";

        new accounts(server.transport(session), session).logout();

        assertNull(session.token);
        assertNull(session.renewal);
        assertEquals("le jeton d'appareil désigne l'appareil, il reste", "d1", session.device);
        assertTrue(server.requests.isEmpty());
    }

    @Test
    public void laRevocationPorteLesJetonsDonnesEtNonCeuxDuStockage() {
        final fakeServer server = new fakeServer().answer("revokeSession", fakeServer.ok(""));
        final fakeServer.memory session = new fakeServer.memory(null, null);

        final result<Boolean> revoked = new accounts(server.transport(session), session).revoke("t1", "r1");

        assertTrue(revoked.successful());
        final fakeServer.request request = server.requests.get(0);
        assertEquals("revokeSession", request.route());
        assertEquals("t1", request.token());
        assertEquals("r1", request.form().get("renewalToken"));
    }

    @Test
    public void rienARevoquerNEnvoieRien() {
        final fakeServer server = new fakeServer();
        final fakeServer.memory session = new fakeServer.memory(null, null);

        new accounts(server.transport(session), session).revoke(null, " ");

        assertTrue(server.requests.isEmpty());
    }
    @Test
    public void leProfilSeLitAvecLeJetonDeLaSessionSansParametre() {
        final fakeServer server = new fakeServer().answer(accounts.ROUTE_PROFILE,
                fakeServer.ok("\"User\":[{\"auth\":\"ok\",\"model\":\"{\\\"idUser\\\":\\\"g-1\\\"}\"}]"));
        final fakeServer.memory session = new fakeServer.memory("t10s_abc", "t10r_one");

        final result<com.projectt48.T6.model.modelUserExtra> profile = new accounts(server.transport(session), session).profile();

        assertTrue(profile.successful());
        assertEquals("g-1", profile.value().getIdUser());
        assertEquals("t10s_abc", server.requests.get(0).token());
        assertTrue(server.requests.get(0).form().isEmpty());
    }

    @Test
    public void aLostProfileIsWrittenAgainWithTheTokenOfTheSession() {
        final fakeServer server = new fakeServer().answer(accounts.ROUTE_RECREATE_PROFILE,
                fakeServer.ok("\"User\":[{\"auth\":\"ok\",\"model\":\"{\\\"idUser\\\":\\\"g-1\\\"}\"}]"));
        final fakeServer.memory session = new fakeServer.memory("t10s_abc", "t10r_one");

        final result<com.projectt48.T6.model.modelUserExtra> profile =
                new accounts(server.transport(session), session).recreateProfile("Ada", null, true);

        assertTrue(profile.successful());
        assertEquals("g-1", profile.value().getIdUser());
        assertEquals("t10s_abc", server.requests.get(0).token());
        assertEquals("the account is the one of the token: only what the person gave is sent",
                java.util.Set.of("name", "signature", "read13Circle"), server.requests.get(0).form().keySet());
    }

    @Test
    public void unProfilAbsentEstDit() {
        final fakeServer server = new fakeServer().answer(accounts.ROUTE_PROFILE, fakeServer.refused("profileMissing"));
        final fakeServer.memory session = new fakeServer.memory("t10s_abc", null);
        assertEquals("profileMissing", new accounts(server.transport(session), session).profile().reason());
    }
}
