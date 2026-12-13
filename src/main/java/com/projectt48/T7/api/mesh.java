package com.projectt48.T7.api;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.projectt48.T6.enums.enumWs;
import com.projectt48.T6.model.modelKeyPrivateUser;
import com.projectt48.T6.model.mesh.modelMeshSignal;
import com.projectt48.T7.interfaces.meshListener;
import com.projectt48.T7.interfaces.meshStore;
import com.projectt48.T7.interfaces.rtcEngine;
import com.projectt48.T7.part.meshNetwork;
import com.projectt48.T7.internal.net.reader;
import com.projectt48.T7.internal.net.transport;
import com.projectt48.T7.records.iceServers;
import com.projectt48.T7.records.result;
import com.projectt48.T7.records.serverResponse;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * The serverless groups (HiF SANS-SERVEUR.md, owner 2026-11-15): groups whose members are linked to one another by
 * WebRTC, HiF only putting them in contact. Creating one needs the right to create complex contents (a Master has it)
 * and costs what an event costs; one group at a time; as many members as the creator's circle allows (12 at most).
 *
 * <p>The host starts it once the account is known ({@link #start}); the links come when the stream is open. The
 * returned {@link meshNetwork} is what the host asks: create, invite, accept, send…
 */
public final class mesh {

    /** No right to create: {@code server().buyComplexContent} buys it. */
    public static final String REASON_COMPLEX = "complex";
    /** Not enough spendable points. */
    public static final String REASON_POINTS = "points";
    /** A fallen account creates nothing. */
    public static final String REASON_STATUS = "status";
    /** The thirteenth circle. */
    public static final String REASON_CIRCLE13 = serverResponse.REASON_CIRCLE13;
    /** The creator lost the right, or is fallen or banished: the group is deleted on every phone. */
    public static final String REASON_REVOKED = "revoked";
    /** The creator cancelled this account's invitation before it answered (T7 1.28.0). */
    public static final String REASON_CANCELLED = "cancelled";
    /** The creator deleted the group: it is deleted on every phone. */
    public static final String REASON_DELETED = "deleted";
    /** One group at a time: this account's group must be deleted before another is created. */
    public static final String REASON_EXISTS = "exists";
    /** HiF holds no group of this account (nothing to delete). */
    public static final String REASON_NONE = "none";
    /** One group per account, created or joined: close the connection to the current one first. */
    public static final String REASON_ONE = "one";
    /** HiF's relay is off: the links go direct only, where both members allow it. */
    public static final String REASON_OFF = "off";
    /** The HiF's administration switched the ephemeral groups off (HiF beta-106). */
    public static final String REASON_DISABLED = "disabled";
    /** The HiF's relay port is not open or not available (HiF beta-106). */
    public static final String REASON_PORT = "port";

    private final transport transport;
    private final stream stream;
    private volatile @Nullable meshNetwork network;
    private volatile @Nullable ScheduledExecutorService executor;

    /** How often each group is checked with HiF (its creator may have lost the right). */
    static final long CHECK_MINUTES = 30;

    mesh(transport transport, stream stream) {
        this.transport = transport;
        this.stream = stream;
    }

    /**
     * Starts the serverless groups of this account on this device: reads what the store holds, and links when the
     * stream is open and signed. Calling it again gives the same network.
     *
     * @param me     the account
     * @param nameT8 this installation (written in the device certificate)
     */
    public meshNetwork start(String me, String nameT8, meshStore store, rtcEngine engine, meshListener listener) {
        return start(me, nameT8, store, engine, listener, com.projectt48.T7.host.Journal.SILENT);
    }

    /** The same, writing every step of the linking to {@code journal} (channel {@link meshNetwork#TAG}). */
    public synchronized meshNetwork start(String me, String nameT8, meshStore store, rtcEngine engine,
                                          meshListener listener, com.projectt48.T7.host.Journal journal) {
        final meshNetwork running = network;
        if (running != null) return running;
        final ScheduledExecutorService events = Executors.newSingleThreadScheduledExecutor(task -> {
            final Thread thread = new Thread(task, "T7-mesh");
            thread.setDaemon(true);
            return thread;
        });
        final meshNetwork created = new meshNetwork(me, nameT8, server(), store, engine, listener, events,
                System::currentTimeMillis, journal);
        created.start();
        executor = events;
        network = created;
        stream.mesh(created);
        if (stream.privateKey() != null) created.online();
        events.scheduleWithFixedDelay(created::check, CHECK_MINUTES, CHECK_MINUTES, TimeUnit.MINUTES);
        return created;
    }

    /** The network started, or {@code null}. */
    public @Nullable meshNetwork network() {
        return network;
    }

    /** Closes every link and stops (the account signs out): {@link #start} may follow for another account. */
    public synchronized void stop() {
        final meshNetwork running = network;
        network = null;
        stream.mesh(null);
        if (running != null) running.stop();
        final ScheduledExecutorService events = executor;
        executor = null;
        // what was queued is dropped: after a sign out nothing may write for the account any more
        if (events != null) events.shutdownNow();
    }

    // ------------------------------------------------------------------ HiF

    /** What the network asks HiF: the route {@code mesh}, and the stream for the signals. */
    meshNetwork.server server() {
        return new meshNetwork.server() {
            /** What HiF last said of the media of the Vigils, with its keys or its relay. */
            private volatile meshNetwork.mediaRules media = meshNetwork.mediaRules.DEFAULTS;

            @Override
            public meshNetwork.mediaRules media() {
                return media;
            }

            /** Reads the media rules an answer carries (HiF beta-127 on); an older HiF says nothing: kept as they are. */
            private void heard(JsonObject read) {
                try {
                    if (read == null || !read.has("mediaMax")) return;
                    media = new meshNetwork.mediaRules(read.get("mediaMax").getAsInt(),
                            !read.has("images") || read.get("images").getAsBoolean(),
                            !read.has("sounds") || read.get("sounds").getAsBoolean());
                } catch (RuntimeException unreadable) {
                    // kept as they were
                }
            }

            @Override
            public result<iceServers> ice() {
                final serverResponse response = transport.call("mesh", Map.of("action", "ice"));
                if (!response.successful()) return result.failure(response.reason());
                final JsonObject read = reader.firstObject(response.data(), "Mesh");
                if (read == null) return result.failure(serverResponse.REASON_UNREADABLE);
                heard(read);
                try {
                    final List<String> urls = new ArrayList<>();
                    final JsonArray array = read.getAsJsonArray("urls");
                    for (JsonElement url : array) urls.add(url.getAsString());
                    return result.success(new iceServers(List.copyOf(urls), read.get("username").getAsString(),
                            read.get("credential").getAsString(), read.get("expiresAt").getAsLong()));
                } catch (RuntimeException unreadable) {
                    return result.failure(serverResponse.REASON_UNREADABLE);
                }
            }

            @Override
            public result<String> certify(String nameT8, String publicKey) {
                final Map<String, String> parameters = new LinkedHashMap<>();
                parameters.put("action", "certify");
                parameters.put("nameT8", nameT8);
                parameters.put("key", publicKey);
                final serverResponse response = transport.call("mesh", parameters);
                if (!response.successful()) return result.failure(response.reason());
                final String device = reader.text(response.data(), "Mesh", "device");
                return device == null ? result.failure(serverResponse.REASON_UNREADABLE) : result.success(device);
            }

            @Override
            public result<meshNetwork.created> create(String request) {
                final serverResponse response = transport.call("mesh", Map.of("action", "create", "request", request));
                if (!response.successful()) return result.failure(response.reason());
                final JsonObject read = reader.firstObject(response.data(), "Mesh");
                try {
                    return result.success(new meshNetwork.created(read.get("group").getAsString(),
                            read.get("receipt").getAsString(), read.get("cost").getAsDouble(),
                            read.get("iat").getAsLong()));
                } catch (RuntimeException unreadable) {
                    return result.failure(serverResponse.REASON_UNREADABLE);
                }
            }

            @Override
            public result<Long> delete() {
                final serverResponse response = transport.call("mesh", Map.of("action", "delete"));
                if (!response.successful()) return result.failure(response.reason());
                final JsonObject read = reader.firstObject(response.data(), "Mesh");
                try {
                    return result.success(read.get("deletedAt").getAsLong());
                } catch (RuntimeException unreadable) {
                    return result.failure(serverResponse.REASON_UNREADABLE);
                }
            }

            @Override
            public result<Map<String, String>> keys() {
                final serverResponse response = transport.call("mesh", Map.of("action", "keys"));
                if (!response.successful()) return result.failure(response.reason());
                final JsonObject read = reader.firstObject(response.data(), "Mesh");
                heard(read);
                try {
                    final Map<String, String> keys = new LinkedHashMap<>();
                    for (Map.Entry<String, JsonElement> entry : read.getAsJsonObject("keys").entrySet()) {
                        keys.put(entry.getKey(), entry.getValue().getAsString());
                    }
                    return result.success(keys);
                } catch (RuntimeException unreadable) {
                    return result.failure(serverResponse.REASON_UNREADABLE);
                }
            }

            @Override
            public result<Boolean> relay(boolean reachable) {
                final serverResponse response = transport.call("mesh",
                        Map.of("action", "relay", "ok", String.valueOf(reachable)));
                if (!response.successful()) return result.failure(response.reason());
                final JsonObject read = reader.firstObject(response.data(), "Mesh");
                try {
                    return result.success(read != null && read.has("blocked") && read.get("blocked").getAsBoolean());
                } catch (RuntimeException unreadable) {
                    return result.failure(serverResponse.REASON_UNREADABLE);
                }
            }

            @Override
            public boolean signal(modelMeshSignal signal) {
                final modelKeyPrivateUser keys = stream.privateKey();
                if (keys == null || keys.getKeyMesh() == null || keys.getKeyMesh().isEmpty()) return false;
                return stream.send(enumWs.meshSignalWs, signal, keys.getKeyMesh());
            }
        };
    }
}
