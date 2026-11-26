package com.projectt48.T7.api;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonArray;
import com.projectt48.T6.enums.enumWs;
import com.projectt48.T6.model.modelGroup;
import com.projectt48.T7.interfaces.streamListener;
import com.projectt48.T7.internal.net.wsConnection;
import com.projectt48.T7.internal.net.encryption;
import com.projectt48.T7.internal.net.fakeServer;

import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

/**
 * The resume of the stream after a cut (HiF 2.0.0-beta-36), on a fake WebSocket: the header, the greeting, numbered
 * frames read once, the acknowledgements, the frames of this side sent again after a resume or dropped after a new
 * stream, and the close of a reconnection that lets HiF keep the stream.
 */
public class streamResumeTest {

    /** A WebSocket per opening: it keeps the handshake, what is sent and how it is closed. */
    private static final class Network implements wsConnection {
        final List<Map<String, String>> handshakes = new ArrayList<>();
        final List<List<String>> sent = new ArrayList<>();
        final List<Integer> closedWith = new ArrayList<>();
        listener last;

        @Override
        public session open(String url, Map<String, String> headers, listener listener) {
            handshakes.add(Map.copyOf(headers));
            final List<String> mine = new ArrayList<>();
            sent.add(mine);
            last = listener;
            return new session() {
                boolean open = true;

                @Override
                public boolean send(String message) {
                    if (!open) return false;
                    mine.add(message);
                    return true;
                }

                @Override
                public void close(int code, String reason) {
                    open = false;
                    closedWith.add(code);
                }

                @Override
                public boolean isOpen() {
                    return open;
                }
            };
        }

        List<String> lastSent() {
            return sent.getLast();
        }
    }

    private final Network network = new Network();
    private final List<String> events = new ArrayList<>();
    private final AtomicLong now = new AtomicLong(1_000_000);
    private stream stream;

    private final streamListener listener = new streamListener() {
        @Override
        public void onResume(boolean resumed) {
            events.add(resumed ? "resumed" : "fresh");
        }

        @Override
        public void onNewGroup(modelGroup group) {
            events.add("group");
        }

        @Override
        public void onError(Throwable cause) {
            events.add("error:" + cause.getMessage());
        }
    };

    @Before
    public void open() {
        stream = new stream("wss://hif.example.com/", new fakeServer.memory("token", "r1"), network);
        stream.clock(now::get);
        stream.connect("alice", "phone", "0.4.3", listener);
    }

    /** A frame as HiF sends it: encrypted, a new group the listener sees. */
    private static String groupFrame() {
        final JsonArray array = new JsonArray();
        array.add("{\"flag\":\"notificationNewGroupWs\",\"codeVersion\":\"c\",\"numberVersion\":\"1\",\"date\":1}");
        array.add("{}");
        return encryption.encrypt(array.toString());
    }

    private void fromHif(String text) {
        network.last.onMessage(text);
    }

    private String epochGreeting(String epoch, boolean resumed, long ack) {
        return stream.HELLO + " " + epoch + " " + (resumed ? "resumed" : "fresh") + " " + ack;
    }

    @Test
    public void theFirstConnectionAsksForANewNumberedStream() {
        assertEquals("new", network.handshakes.getFirst().get(stream.HEADER_RESUME));
    }

    @Test
    public void aHifWithoutTheResumeWorksAsBefore() {
        fromHif(groupFrame());
        assertEquals(List.of("group"), events);
        assertTrue(stream.send(enumWs.registeredUserWs, null, "key"));
        assertFalse("not numbered", network.lastSent().getLast().startsWith("~"));
        assertTrue(stream.pendingNumbers().isEmpty());
    }

    @Test
    public void numberedFramesAreReadOnceAndInOrder() {
        fromHif(epochGreeting("streamAAAA", false, 0));
        fromHif("~1 " + groupFrame());
        fromHif("~2 " + groupFrame());
        fromHif("~2 " + groupFrame());
        assertEquals(List.of("fresh", "group", "group"), events);
        assertEquals("streamAAAA 2", stream.resumeHeader());
    }

    @Test
    public void aCutResumesWithTheStreamAndTheLastFrameRead() {
        fromHif(epochGreeting("streamAAAA", false, 0));
        fromHif("~1 " + groupFrame());
        network.last.onClose(1006, "");
        stream.connect("alice", "phone", "0.4.3", listener);
        assertEquals("streamAAAA 1", network.handshakes.getLast().get(stream.HEADER_RESUME));

        fromHif(epochGreeting("streamAAAA", true, 0));
        fromHif("~2 " + groupFrame());
        assertEquals(List.of("fresh", "group", "resumed", "group"), events);
    }

    @Test
    public void framesHifDidNotReceiveAreSentAgainAfterAResume() {
        fromHif(epochGreeting("streamAAAA", false, 0));
        assertTrue(stream.send(enumWs.registeredUserWs, null, "k"));
        assertTrue(stream.send(enumWs.registeredUserWs, null, "k"));
        assertTrue(network.lastSent().get(0).startsWith("~1 "));
        assertTrue(network.lastSent().get(1).startsWith("~2 "));
        fromHif(stream.ACK + " 1");
        assertEquals(List.of(2L), stream.pendingNumbers());

        network.last.onClose(1006, "");
        stream.connect("alice", "phone", "0.4.3", listener);
        // HiF received nothing more than frame 1: frame 2 goes again, first
        fromHif(epochGreeting("streamAAAA", true, 1));
        assertEquals(1, network.lastSent().size());
        assertTrue(network.lastSent().getFirst().startsWith("~2 "));
        assertTrue(stream.send(enumWs.registeredUserWs, null, "k"));
        assertTrue(network.lastSent().getLast().startsWith("~3 "));
    }

    @Test
    public void aNewStreamDropsWhatThisSideKept() {
        fromHif(epochGreeting("streamAAAA", false, 0));
        stream.send(enumWs.registeredUserWs, null, "k");
        network.last.onClose(1006, "");
        stream.connect("alice", "phone", "0.4.3", listener);
        fromHif(epochGreeting("streamBBBB", false, 0));
        assertTrue("nothing sent again", network.lastSent().isEmpty());
        assertTrue(stream.pendingNumbers().isEmpty());
        stream.send(enumWs.registeredUserWs, null, "k");
        assertTrue("numbers start again", network.lastSent().getLast().startsWith("~1 "));
        assertEquals("streamBBBB 0", stream.resumeHeader());
        assertEquals(List.of("fresh", "fresh"), events);
    }

    @Test
    public void hifFramesAreAcknowledgedEverySixteenOrAfterADelay() {
        fromHif(epochGreeting("streamAAAA", false, 0));
        for (int i = 1; i < stream.ACK_EVERY; i++) fromHif("~" + i + " " + groupFrame());
        assertTrue(network.lastSent().isEmpty());
        fromHif("~" + stream.ACK_EVERY + " " + groupFrame());
        assertEquals(List.of(stream.ACK + " " + stream.ACK_EVERY), network.lastSent());

        fromHif("~17 " + groupFrame());
        assertEquals(1, network.lastSent().size());
        now.addAndGet(stream.ACK_AFTER_MILLIS);
        fromHif("~18 " + groupFrame());
        assertEquals(stream.ACK + " 18", network.lastSent().getLast());
    }

    @Test
    public void anOwnFrameCarriesThePendingAcknowledgement() {
        fromHif(epochGreeting("streamAAAA", false, 0));
        fromHif("~1 " + groupFrame());
        stream.send(enumWs.registeredUserWs, null, "k");
        assertEquals(stream.ACK + " 1", network.lastSent().get(0));
        assertTrue(network.lastSent().get(1).startsWith("~1 "));
    }

    @Test
    public void aReconnectionClosesTheOldConnectionWithoutEndingTheStream() {
        stream.connect("alice", "phone", "0.4.3", listener);
        assertEquals(List.of(stream.CLOSE_RECONNECT), network.closedWith);
        stream.close();
        assertEquals(List.of(stream.CLOSE_RECONNECT, 1000), network.closedWith);
    }

    @Test
    public void aMissingFrameMakesTheApplicationReadAgain() {
        fromHif(epochGreeting("streamAAAA", false, 0));
        fromHif("~1 " + groupFrame());
        fromHif("~3 " + groupFrame());
        assertEquals(List.of("fresh", "group", "fresh", "group"), events);
    }

    @Test
    public void theGreetingOfAReplacedConnectionIsIgnored() {
        final wsConnection.listener old = network.last;
        stream.connect("alice", "phone", "0.4.3", listener);
        old.onMessage(epochGreeting("streamOLD1", false, 0));
        assertTrue(events.isEmpty());
        assertEquals("new", stream.resumeHeader());
    }
}
