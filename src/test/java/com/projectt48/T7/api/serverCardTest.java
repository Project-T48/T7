package com.projectt48.T7.api;

import com.projectt48.T7.internal.net.fakeServer;
import com.projectt48.T7.records.result;
import com.projectt48.T7.records.serverCard;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/** The card a T8 shows before taking a server as its master: address and fingerprint of its signing key. */
public class serverCardTest {

    private static server serverAnswering(String codeReturn) {
        final fakeServer network = new fakeServer().answer("selectHiF", fakeServer.ok("\"Code_Return\":[" + codeReturn + "]"));
        return new server(network.transport(new fakeServer.memory(null, null)));
    }

    @Test
    public void theCardGivesTheAddressAndTheKey() {
        final result<serverCard> card = serverAnswering(
                "{\"idHiF\":\"h1\",\"serverOrigin\":\"https://hif.example.org\",\"serverKid\":\"ABCDEFGHIJKLMNOP\"}").card();

        assertTrue(card.successful());
        assertEquals("h1", card.value().idHiF());
        assertEquals("https://hif.example.org", card.value().origin());
        assertEquals("ABCD EFGH IJKL MNOP", card.value().fingerprint());
        assertTrue(card.value().hasKey());
    }

    @Test
    public void theCardSaysTheMajorVersion() {
        assertEquals(2, serverAnswering("{\"idHiF\":\"h1\",\"majorVersionHiF\":2,\"codeVersionHiF\":\"2.0.0-beta-58\"}")
                .card().value().major());
        assertEquals("an older HiF: the first number of its version", 2,
                serverAnswering("{\"idHiF\":\"h1\",\"codeVersionHiF\":\"2.0.0-beta-57\"}").card().value().major());
        assertEquals("nothing said", 0, serverAnswering("{\"idHiF\":\"h1\"}").card().value().major());
        assertEquals("unreadable", 0, serverAnswering("{\"idHiF\":\"h1\",\"majorVersionHiF\":\"deux\"}").card().value().major());
    }

    @Test
    public void anOlderServerWithoutKeyGivesACardThatCannotBePinned() {
        final result<serverCard> card = serverAnswering("{\"idHiF\":\"h1\"}").card();

        assertTrue(card.successful());
        assertEquals("", card.value().origin());
        assertNull(card.value().kid());
        assertFalse(card.value().hasKey());
        assertEquals("", card.value().fingerprint());
    }

    @Test
    public void aRefusalIsAFailure() {
        final fakeServer network = new fakeServer().answer("selectHiF", fakeServer.refused("connexion"));
        assertFalse(new server(network.transport(new fakeServer.memory(null, null))).card().successful());
    }

    @Test
    public void theCardSaysWhatTheServerSwitchedOff() {
        final result<java.util.Set<com.projectt48.T6.enums.enumGroupContent>> off =
                serverAnswering("{\"idHiF\":\"h1\",\"disabledContent\":\"image,location,event,future\"}")
                        .disabledContents();
        assertTrue(off.successful());
        assertEquals(java.util.EnumSet.of(com.projectt48.T6.enums.enumGroupContent.image,
                com.projectt48.T6.enums.enumGroupContent.location, com.projectt48.T6.enums.enumGroupContent.event),
                off.value());
        // a server older than HiF beta-32 offers everything
        assertTrue(serverAnswering("{\"idHiF\":\"h1\"}").disabledContents().value().isEmpty());
        assertTrue(serverAnswering("{\"idHiF\":\"h1\",\"disabledContent\":\"\"}").disabledContents().value().isEmpty());
    }

    @Test
    public void theCardSaysTheStateOfTheEphemeralGroups() {
        final com.projectt48.T7.records.instanceContents port =
                serverAnswering("{\"idHiF\":\"h1\",\"meshState\":\"port\"}").contents().value();
        assertEquals("port", port.meshState());
        assertTrue(port.meshOffered());
        assertFalse(serverAnswering("{\"idHiF\":\"h1\",\"meshState\":\"disabled\"}").contents().value()
                .meshOffered());
        // a server older than HiF beta-106 says nothing: offered, HiF refuses anyway
        assertEquals("on", serverAnswering("{\"idHiF\":\"h1\"}").contents().value().meshState());
    }

    @Test
    public void theCardGivesTheIdentityOfTheInstance() {
        final serverCard card = serverAnswering("{\"idHiF\":\"h1\",\"instanceProfile\":{\"name\":\" Hif des Alpes \","
                + "\"description\":\"Une instance de montagne.\",\"logo\":\"0123456789abcdef\"}}").card().value();
        assertEquals("Hif des Alpes", card.profile().name());
        assertEquals("Une instance de montagne.", card.profile().description());
        assertEquals("0123456789abcdef", card.profile().logo());
        assertTrue(card.profile().hasLogo());
    }

    @Test
    public void aServerThatSaysNothingOfItselfHasNoIdentity() {
        assertTrue(serverAnswering("{\"idHiF\":\"h1\"}").card().value().profile().isEmpty());
        assertTrue("unreadable", serverAnswering("{\"idHiF\":\"h1\",\"instanceProfile\":\"x\"}").card().value()
                .profile().isEmpty());
        assertTrue(new serverCard("h1", "", null, 2).profile().isEmpty());
    }

    @Test
    public void theLogoHasAnAddressOfItsOwnPerVersion() {
        final resources files = new resources("https://hif.example.org/");
        assertEquals("https://hif.example.org/instanceLogo?v=0123456789abcdef", files.instanceLogoUrl("0123456789abcdef"));
        assertNull(files.instanceLogoUrl(""));
        assertNull(files.instanceLogoUrl(null));
        assertNull("not a digest", files.instanceLogoUrl("../x"));
    }
}
