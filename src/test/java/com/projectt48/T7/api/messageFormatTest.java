package com.projectt48.T7.api;

import com.projectt48.T6.enums.enumRefMedia;
import com.projectt48.T6.model.format.enumMessageFormat;
import com.projectt48.T6.model.format.modelMessageFormat;
import com.projectt48.T6.model.format.modelTextCard;
import com.projectt48.T6.model.format.modelVeil;
import com.projectt48.T7.account.CircleRule;
import com.projectt48.T7.account.MediaKind;
import com.projectt48.T7.chat.MessageFormats;
import com.projectt48.T7.internal.net.fakeServer;
import com.projectt48.T7.records.messagePage;
import com.projectt48.T7.records.result;
import org.junit.Test;

import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/** The forms of a message (HiF FORMATS.md, owner 2026-12-13). */
public class messageFormatTest {

    private static messages on(fakeServer server) {
        return new messages(server.transport(new fakeServer.memory("t", null)));
    }

    /** A circle granting these media kinds only. */
    private static CircleRule granting(Set<MediaKind> kinds) {
        return (CircleRule) Proxy.newProxyInstance(CircleRule.class.getClassLoader(), new Class<?>[]{CircleRule.class},
                (proxy, method, args) -> {
                    if (method.getName().equals("grants")) return kinds.contains((MediaKind) args[0]);
                    throw new UnsupportedOperationException(method.getName());
                });
    }

    @Test
    public void theCircleOpensTheFormsItsMediaAllow() {
        assertEquals(List.of(enumMessageFormat.classic, enumMessageFormat.textCard),
                MessageFormats.open(granting(Set.of())));
        assertEquals(List.of(enumMessageFormat.classic, enumMessageFormat.textCard, enumMessageFormat.beforeAfter,
                        enumMessageFormat.annotated),
                MessageFormats.open(granting(Set.of(MediaKind.IMAGE))));
        assertTrue(MessageFormats.open(granting(Set.of(MediaKind.IMAGE, MediaKind.SOUND)))
                .contains(enumMessageFormat.soundSlideshow));
    }

    @Test
    public void eachFormCarriesItsMediaInOrder() {
        final modelMessageFormat slideshow = modelMessageFormat.of(enumMessageFormat.soundSlideshow);
        assertNull(MessageFormats.problem(slideshow,
                List.of(enumRefMedia.simpleImage, enumRefMedia.simpleImage, enumRefMedia.simpleSound)));
        assertEquals("media", MessageFormats.problem(slideshow,
                List.of(enumRefMedia.simpleSound, enumRefMedia.simpleImage)));
        assertEquals("media", MessageFormats.problem(modelMessageFormat.of(enumMessageFormat.beforeAfter),
                List.of(enumRefMedia.simpleImage, enumRefMedia.simpleVideo)));
        assertEquals("veil", MessageFormats.problem(new modelMessageFormat(enumMessageFormat.classic, null, null,
                new modelVeil(modelVeil.OTHER, " "), false, 1), List.of(enumRefMedia.simpleImage)));
    }

    @Test
    public void anUnknownLaterFormIsShownAsClassic() {
        assertEquals(enumMessageFormat.classic, MessageFormats.shown(null));
        assertEquals(enumMessageFormat.classic, MessageFormats.shown(
                new modelMessageFormat(enumMessageFormat.textCard, null, null, null, false, 2)));
        assertEquals(enumMessageFormat.voiceNote, MessageFormats.shown(modelMessageFormat.of(enumMessageFormat.voiceNote)));
    }

    @Test
    public void aFormIsSentWithTheCountOfItsMedia() {
        final fakeServer server = new fakeServer().answer("insertMessage", fakeServer.ok("\"Code_Return\":\"reussite\""));
        final modelMessageFormat card = new modelMessageFormat(enumMessageFormat.textCard,
                new modelTextCard("Bonjour", modelTextCard.PLAIN, modelTextCard.CENTER), null, null, false, 1);

        assertTrue(on(server).send("g1", "ana", "m1", "", List.of(), card, 5L).successful());

        assertEquals("0", server.requests.get(0).form().get("mediaContent"));
        assertTrue(server.requests.get(0).form().get("format").contains("\"textCard\""));
    }

    @Test
    public void aFormThatDoesNotHoldIsNotSent() {
        final fakeServer server = new fakeServer();
        final result<String> sent = on(server).send("g1", "ana", "m1", "", List.of(enumRefMedia.simpleImage),
                modelMessageFormat.of(enumMessageFormat.beforeAfter), 5L);
        assertFalse(sent.successful());
        assertEquals(messages.REASON_FORMAT, sent.reason());
        assertTrue(server.requests.isEmpty());
    }

    @Test
    public void aPageGivesTheFormBack() {
        final fakeServer server = new fakeServer().answer("selectMessageOneGroup", fakeServer.ok(
                "\"MessageGroup\":[{\"idMessage\":\"m9\",\"idUser\":\"ana\",\"message\":\"\",\"date\":\"9000\","
                        + "\"format\":{\"format\":\"textCard\",\"card\":{\"text\":\"Salut\",\"style\":\"plain\","
                        + "\"align\":\"center\"},\"viewOnce\":false,\"version\":1}},"
                        + "{\"idMessage\":\"m10\",\"idUser\":\"ben\",\"message\":\"b\",\"date\":\"10000\"}]"));
        final messagePage page = on(server).latest("g1", 45).value();
        assertEquals("Salut", page.messages().get(0).getFormat().card().text());
        assertNull(page.messages().get(1).getFormat());
    }

    @Test
    public void aSingleViewIsSpentForAReaderOnceHiFGivesItWithoutMedia() {
        final com.projectt48.T6.model.modelMessageGroup message = new com.projectt48.T6.model.modelMessageGroup();
        message.setIdUser("ana");
        message.setFormat(new modelMessageFormat(enumMessageFormat.classic, null, null, null, true, 1));
        assertTrue(MessageFormats.spent(message, "ben"));
        assertFalse("its author keeps it", MessageFormats.spent(message, "ana"));
        message.getMediaSends().add(new com.projectt48.T6.model.modelMediaSend());
        assertFalse(MessageFormats.spent(message, "ben"));
    }
}
