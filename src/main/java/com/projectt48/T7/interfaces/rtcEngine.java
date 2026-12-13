package com.projectt48.T7.interfaces;

import com.projectt48.T7.records.iceServers;
import org.jspecify.annotations.Nullable;

import java.util.function.Consumer;

/**
 * The WebRTC of the host (HiF SANS-SERVEUR.md §2): T7 decides who links to whom and what travels; the host brings the
 * mechanics (libwebrtc on Android), with data channels only. T7 runs on the JVM
 * and on Android, and its tests run with a fake engine.
 *
 * <p>The descriptions are complete: the host waits until its candidates are gathered before handing an offer or an
 * answer over (no trickle), so one offer and one answer make a link.
 */
public interface rtcEngine {

    /**
     * A new link to one member.
     *
     * @param ice       STUN and the relay of HiF; {@code null} when HiF's relay is off
     * @param relayOnly true: only through the relay ({@code iceTransportPolicy = relay}), the member never sees this
     *                  device's address; false: direct first (both members allowed it)
     * @param events    what the link reports, on any thread
     */
    peer create(@Nullable iceServers ice, boolean relayOnly, events events);

    /**
     * Tests whether this device reaches HiF's relay: gathers candidates through it only and says whether one came
     * (owner, 2026-12-07: HiF must not offer a flow it cannot carry). Answered once, on any thread, within 15 s.
     *
     * @param reachable true: a relay candidate came; false: none; {@code null}: this engine cannot tell (the default)
     */
    default void probe(iceServers ice, Consumer<@Nullable Boolean> reachable) {
        reachable.accept(null);
    }

    /** One link, from its offer to its close. */
    interface peer {

        /** The side that offers: creates the data channel and the offer; {@code done} gets the complete description. */
        void offer(Consumer<String> done, Consumer<String> failed);

        /** The side that answers an offer; {@code done} gets the complete answer. */
        void answer(String offer, Consumer<String> done, Consumer<String> failed);

        /** The offering side takes the answer. */
        void accept(String answer);

        /** Sends a text over the data channel; false when it is not open. */
        boolean send(String text);

        /** Closes the link; {@link events#onClosed} follows. */
        void close();

        /**
         * The path the open link took (2026-12-08: the member's sheet says « Relié en direct » or « Relié par le
         * relais »): {@link #ROUTE_DIRECT}, {@link #ROUTE_RELAY}, or {@code null} while the engine cannot tell.
         */
        default @Nullable String route() {
            return null;
        }

        /**
         * The bytes sent and not gone yet on the data channel (2026-12-13: media pieces are sent at the pace of the
         * link, never all at once); 0 when the engine cannot tell.
         */
        default long buffered() {
            return 0;
        }
    }

    /** {@link peer#route()}: from device to device, nothing through HiF. */
    String ROUTE_DIRECT = "direct";
    /** {@link peer#route()}: through the relay of HiF. */
    String ROUTE_RELAY = "relay";

    /** What a link reports. */
    interface events {

        /** The data channel is open. */
        void onOpen();

        /** A text came over the data channel. */
        void onText(String text);

        /** The link is gone (closed, failed, or the other side left). */
        void onClosed();

        /** What was waiting on the data channel went out: more can be sent. */
        default void onDrained() {
        }
    }
}
