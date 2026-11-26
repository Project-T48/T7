/*
 *
 */
package com.projectt48.T7.internal.net;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.projectt48.T7.internal.net.httpCall;
import com.projectt48.T7.records.renewalOutcome;
import com.projectt48.T7.records.serverResponse;

import org.junit.Test;

import java.util.Map;

/**
 * La session que le serveur a perdue (redémarrage, expiration) se rouvre avec le jeton de renouvellement, et l'appel
 * refusé est rejoué une fois ; un refus du serveur déconnecte, une panne ne fait que remettre à plus tard.
 */
public class transportRenewalTest {

    private static final Map<String, String> PARAMS = Map.of("idGroup", "g1");

    @Test
    public void unRefusDeSessionEstRenouveleEtLAppelRejoueAvecLeNouveauJeton() {
        final fakeServer server = new fakeServer()
                .answer("selectGroups", fakeServer.status(401))
                .answer("renewSession", fakeServer.renewed("new", "r2"))
                .answer("selectGroups", fakeServer.ok("\"Groups\":[]"));
        final fakeServer.memory session = new fakeServer.memory("old", "r1");
        session.device = "d1";

        final serverResponse response = server.transport(session).call("selectGroups", PARAMS);

        assertTrue(response.successful());
        assertEquals("new", session.token);
        assertEquals("r2", session.renewal);
        assertEquals(3, server.requests.size());
        final fakeServer.request renewal = server.requests.get(1);
        assertEquals("renewSession", renewal.route());
        // le jeton refusé ne repart pas avec la demande de renouvellement
        assertNull(renewal.token());
        assertEquals("r1", renewal.form().get("renewalToken"));
        assertEquals("d1", renewal.form().get("deviceToken"));
        assertEquals("old", server.requests.get(0).token());
        assertEquals("new", server.requests.get(2).token());
        assertEquals("g1", server.requests.get(2).form().get("idGroup"));
    }

    @Test
    public void unRenouvellementRefuseEffaceLesDeuxJetonsEtDitSession() {
        final fakeServer server = new fakeServer()
                .answer("selectGroups", fakeServer.status(401))
                .answer("renewSession", fakeServer.refused(transport.REASON_RENEWAL_REFUSED));
        final fakeServer.memory session = new fakeServer.memory("old", "r1");

        final serverResponse response = server.transport(session).call("selectGroups", PARAMS);

        assertEquals(serverResponse.REASON_SESSION, response.reason());
        assertNull(session.token);
        assertNull(session.renewal);
    }

    @Test
    public void unServeurQuiNeRepondPasGardeLeJetonDeRenouvellementEtDitReseau() {
        // réseau coupé, panne, autre motif, réponse sans session lisible
        for (httpCall.httpResponse unanswered : new httpCall.httpResponse[]{fakeServer.status(0), fakeServer.status(503),
                fakeServer.refused("unknown"), fakeServer.ok("")}) {
            final fakeServer server = new fakeServer()
                    .answer("selectGroups", fakeServer.status(401))
                    .answer("renewSession", unanswered);
            final fakeServer.memory session = new fakeServer.memory("old", "r1");

            final serverResponse response = server.transport(session).call("selectGroups", PARAMS);

            assertEquals(String.valueOf(unanswered), serverResponse.REASON_NETWORK, response.reason());
            assertNull(session.token);
            assertEquals(String.valueOf(unanswered), "r1", session.renewal);
        }
    }

    @Test
    public void sansJetonDeRenouvellementUnRefusDeSessionDeconnecteCommeAvant() {
        final fakeServer server = new fakeServer().answer("selectGroups", fakeServer.status(401));
        final fakeServer.memory session = new fakeServer.memory("old", null);

        final serverResponse response = server.transport(session).call("selectGroups", PARAMS);

        assertEquals(serverResponse.REASON_SESSION, response.reason());
        assertNull(session.token);
        assertEquals(1, server.requests.size());
    }

    @Test
    public void unAppelQuiAttendaitTrouveLaSessionDejaRouverteEtNeRenouvellePas() {
        // la rafale des appels refusés ensemble : le premier a déjà renouvelé, le suivant voit un autre jeton
        final fakeServer server = new fakeServer();
        final fakeServer.memory session = new fakeServer.memory("new", "r2");

        assertEquals(renewalOutcome.RENEWED, server.transport(session).renew("old"));
        assertTrue(server.requests.isEmpty());
        assertEquals("r2", session.renewal);
    }

    @Test
    public void unAppelRejoueEtRefuseEncoreEstUneSessionPerdue() {
        final fakeServer server = new fakeServer()
                .answer("selectGroups", fakeServer.status(401))
                .answer("renewSession", fakeServer.renewed("new", "r2"))
                .answer("selectGroups", fakeServer.status(401));
        final fakeServer.memory session = new fakeServer.memory("old", "r1");

        final serverResponse response = server.transport(session).call("selectGroups", PARAMS);

        assertEquals(serverResponse.REASON_SESSION, response.reason());
        assertNull(session.token);
        assertEquals(1, server.count("renewSession"));
    }

    @Test
    public void unAppelSansJetonApresUneSessionPerdueRenouvelleAussi() {
        final fakeServer server = new fakeServer()
                .answer("selectGroups", fakeServer.status(401))
                .answer("renewSession", fakeServer.renewed("new", "r2"))
                .answer("selectGroups", fakeServer.ok(""));
        final fakeServer.memory session = new fakeServer.memory(null, "r1");

        assertTrue(server.transport(session).call("selectGroups", PARAMS).successful());
        assertEquals("new", session.token);
    }

    @Test
    public void appelerAvecUnJetonDonneNeRenouvelleJamais() {
        final fakeServer server = new fakeServer().answer("revokeSession", fakeServer.status(401));
        final fakeServer.memory session = new fakeServer.memory("current", "r1");

        final serverResponse response = server.transport(session).callWithToken("revokeSession", Map.of(), "gone");

        assertFalse(response.successful());
        assertEquals("gone", server.requests.get(0).token());
        assertEquals("current", session.token);
        assertEquals("r1", session.renewal);
    }
    @Test
    public void unJetonDeT10SeRenouvelleParT10RestEtJamaisParHiF() {
        final fakeServer server = new fakeServer()
                .answer("selectGroups", fakeServer.status(401))
                .answer("selectGroups", fakeServer.ok("\"Groups\":[]"));
        final fakeServer.memory session = new fakeServer.memory("t10s_old", "t10r_one");
        final transport transport = server.transport(session);
        transport.restRenewal(() -> {
            session.renewal = "t10r_two";
            session.token = "t10s_new";
            return renewalOutcome.RENEWED;
        });

        assertTrue(transport.call("selectGroups", PARAMS).successful());
        assertEquals("t10s_new", server.requests.get(1).token());
        assertFalse(server.requests.stream().anyMatch(request -> "renewSession".equals(request.route())));
    }

    @Test
    public void sansRenouvellementT10BrancheUnJetonT10NestPasPresenteAHiF() {
        final fakeServer server = new fakeServer().answer("selectGroups", fakeServer.status(401));
        final fakeServer.memory session = new fakeServer.memory("t10s_old", "t10r_one");

        assertEquals(serverResponse.REASON_SESSION, server.transport(session).call("selectGroups", PARAMS).reason());
        assertEquals(1, server.requests.size());
        assertEquals("le jeton est gardé pour T10-rest", "t10r_one", session.renewal);
    }
}
