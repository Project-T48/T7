package com.projectt48.T7.net;

import com.projectt48.T7.host.Journal;
import com.projectt48.T7.internal.net.OkHttpNetwork;
import okhttp3.OkHttpClient;

/**
 * The one network of a process (HiF T8-VERS-T7.md, phase 1, owner's decision M5): every call, stream and file of
 * every Temple goes through it, on one pool of connections with one set of delays. A host makes it once with
 * {@link #create} and gives it to every {@code clientT7} it builds.
 *
 * <p>The failures of the network (a refused handshake, a cut connection, a silent stream) go to the
 * {@link Journal} given here, one line each, never with a header or a body.
 */
public interface Network {

    /** How a stream knows that its connection still lives: T7 pings, and cuts the stream when a pong is missing. */
    enum Liveness {
        /** A ping every 40 s, a dead line seen within 80 s: the stream of the Sanctuary. */
        ACTIVE,
        /** A ping every 75 s, a dead line seen within 150 s, the radio of a phone waking less: the Shrines. */
        LIGHT
    }

    /** Makes the network of this process. */
    static Network create(Journal journal) {
        return OkHttpNetwork.create(journal);
    }

    /**
     * The client of this network, lent to the display libraries that need an OkHttp client of their own (MapLibre,
     * Glide, Media3; owner's decision M6, 2026-11-26): they share its pool of connections. It is the one place where
     * the engine shows in T7's API. A host that needs other delays or an interceptor derives them with
     * {@code client().newBuilder()}, which keeps the shared pool.
     */
    OkHttpClient client();
}
