/*
 *
 */
package com.projectt48.T7.api;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.projectt48.T7.interfaces.streamListener;
import com.projectt48.T7.internal.net.wsConnection;
import com.projectt48.T7.internal.net.fakeServer;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Le flux face à une session que le serveur a perdue : il la rouvre avant de s'ouvrir, ou après un handshake refusé,
 * et ne dit « session perdue » que lorsqu'elle ne se rouvre pas.
 */
public class streamRenewalTest {

    /** Un WebSocket qui garde le handshake et laisse le test jouer les réponses du transport. */
    private static final class Network implements wsConnection {
        final List<Map<String, String>> handshakes = new ArrayList<>();
        listener last;

        @Override
        public session open(String url, Map<String, String> headers, listener listener) {
            handshakes.add(Map.copyOf(headers));
            last = listener;
            return new session() {
                @Override
                public boolean send(String message) {
                    return false;
                }

                @Override
                public void close(int code, String reason) {
                }

                @Override
                public boolean isOpen() {
                    return false;
                }
            };
        }
    }

    private static final class Events implements streamListener {
        final List<String> seen = new ArrayList<>();

        @Override
        public void onError(Throwable cause) {
            seen.add("error");
        }

        @Override
        public void onSessionLost() {
            seen.add("sessionLost");
        }
    }

    private final Network network = new Network();
    private final Events events = new Events();

    private stream over(fakeServer server, fakeServer.memory session) {
        return new stream("wss://hif.example.com/", session, network, server.transport(session));
    }

    @Test
    public void unHandshakeRefuseAvecUneSessionRouverteResteUneErreurPassagere() {
        final fakeServer server = new fakeServer().answer("renewSession", fakeServer.renewed("new", "r2"));
        final fakeServer.memory session = new fakeServer.memory("old", "r1");
        over(server, session).connect("u1", "d1", "1", events);

        network.last.onError(new wsConnection.refused(401));

        assertEquals(List.of("error"), events.seen);
        assertEquals("new", session.token);
        assertEquals("old", network.handshakes.get(0).get(stream.HEADER_TOKEN));
    }

    @Test
    public void unHandshakeRefuseSansRenouvellementPossibleEstUneSessionPerdue() {
        final fakeServer server = new fakeServer().answer("renewSession", fakeServer.refused("renewalRefused"));
        final fakeServer.memory session = new fakeServer.memory("old", "r1");
        over(server, session).connect("u1", "d1", "1", events);

        network.last.onError(new wsConnection.refused(401));

        assertEquals(List.of("sessionLost"), events.seen);
        assertNull(session.token);
        assertNull(session.renewal);
    }

    @Test
    public void unHandshakeRefuseSansJetonDeRenouvellementEstUneSessionPerdue() {
        final fakeServer.memory session = new fakeServer.memory("old", null);
        over(new fakeServer(), session).connect("u1", "d1", "1", events);

        network.last.onError(new wsConnection.refused(401));

        assertEquals(List.of("sessionLost"), events.seen);
    }

    @Test
    public void uneAutreErreurDeTransportNeTouchePasALaSession() {
        final fakeServer server = new fakeServer();
        final fakeServer.memory session = new fakeServer.memory("old", "r1");
        over(server, session).connect("u1", "d1", "1", events);

        network.last.onError(new wsConnection.refused(503));
        network.last.onError(new java.io.IOException("reset"));

        assertEquals(List.of("error", "error"), events.seen);
        assertEquals("old", session.token);
        assertTrue(server.requests.isEmpty());
    }

    /** Les fermetures de HiF : 1000 « openFail » après un redémarrage, 1008 « openFail » à l'expiration. */
    @Test
    public void uneFermeturePourSessionRouverteSeRendEnReessayerPlusTard() {
        for (int code : new int[]{1000, 1008}) {
            final List<String> closes = new ArrayList<>();
            final fakeServer server = new fakeServer().answer("renewSession", fakeServer.renewed("new", "r2"));
            final fakeServer.memory session = new fakeServer.memory("old", "r1");
            over(server, session).connect("u1", "d1", "1", new streamListener() {
                @Override
                public void onClose(int closeCode, String reason) {
                    closes.add(closeCode + " " + reason);
                }

                @Override
                public void onSessionLost() {
                    closes.add("sessionLost");
                }
            });

            network.last.onClose(code, "openFail");

            assertEquals(List.of(stream.CLOSE_RETRY + " " + stream.REASON_RENEWED), closes);
            assertEquals("new", session.token);
        }
    }

    @Test
    public void uneFermeturePourSessionQuiNeSeRouvrePasEstUneSessionPerdue() {
        final fakeServer server = new fakeServer().answer("renewSession", fakeServer.refused("renewalRefused"));
        final fakeServer.memory session = new fakeServer.memory("old", "r1");
        over(server, session).connect("u1", "d1", "1", events);

        network.last.onClose(1000, "openFail");

        assertEquals(List.of("sessionLost"), events.seen);
    }

    @Test
    public void lesAutresFermeturesPassentTellesQuelles() {
        final List<String> closes = new ArrayList<>();
        final fakeServer server = new fakeServer();
        final fakeServer.memory session = new fakeServer.memory("old", "r1");
        over(server, session).connect("u1", "d1", "1", new streamListener() {
            @Override
            public void onClose(int closeCode, String reason) {
                closes.add(closeCode + " " + reason);
            }
        });

        // déconnexion depuis un autre appareil, console d'administration
        network.last.onClose(1000, "logout");
        network.last.onClose(1000, "console");

        assertEquals(List.of("1000 logout", "1000 console"), closes);
        assertTrue(server.requests.isEmpty());
        assertEquals("old", session.token);
    }

    @Test
    public void sansSessionLeFluxLaRouvreAvantDeSOuvrir() {
        final fakeServer server = new fakeServer().answer("renewSession", fakeServer.renewed("new", "r2"));
        final fakeServer.memory session = new fakeServer.memory(null, "r1");

        over(server, session).connect("u1", "d1", "1", events);

        assertEquals("new", network.handshakes.get(0).get(stream.HEADER_TOKEN));
        assertTrue(events.seen.isEmpty());
    }

    @Test
    public void sansSessionEtAvecUnRenouvellementRefuseLeFluxNeSOuvrePas() {
        final fakeServer server = new fakeServer().answer("renewSession", fakeServer.refused("renewalRefused"));
        final fakeServer.memory session = new fakeServer.memory(null, "r1");

        over(server, session).connect("u1", "d1", "1", events);

        assertEquals(List.of("sessionLost"), events.seen);
        assertTrue(network.handshakes.isEmpty());
    }

    @Test
    public void sansSessionEtServeurMuetLeFluxReessaieraPlusTard() {
        final fakeServer server = new fakeServer().answer("renewSession", fakeServer.status(0));
        final fakeServer.memory session = new fakeServer.memory(null, "r1");

        over(server, session).connect("u1", "d1", "1", events);

        assertEquals(List.of("error"), events.seen);
        assertEquals("r1", session.renewal);
        assertTrue(network.handshakes.isEmpty());
    }
}
