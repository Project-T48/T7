package com.projectt48.T7.internal.temple;

import com.projectt48.T6.enums.enumAlertType;
import com.projectt48.T6.enums.enumWs;
import com.projectt48.T6.model.modelKeyPrivateUser;
import com.projectt48.T7.interfaces.streamListener;
import com.projectt48.T7.net.Reconnection;
import com.projectt48.T7.temple.TempleSession;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** The fakes of the {@link TempleCore} scenarios: the stream, the host, the reconnection. */
final class TempleFakes {

    private TempleFakes() {
    }

    /** A stream that records what the session does with it. */
    static final class Wire implements TempleWire {
        final List<streamListener> connections = new ArrayList<>();
        final List<String> sent = new ArrayList<>();
        final List<Object> models = new ArrayList<>();
        final List<String> subscriptions = new ArrayList<>();
        int closes;
        boolean transportOpen;
        boolean sendFails;
        long retryAfterMs;

        @Override
        public void connect(String idUser, String device, String version, streamListener listener) {
            connections.add(listener);
            sent.add("connect " + idUser + " " + device + " " + version);
        }

        @Override
        public void close() {
            closes++;
            transportOpen = false;
        }

        @Override
        public boolean send(enumWs flag, @Nullable Object model, @Nullable String actionKey) {
            if (sendFails) return false;
            sent.add(flag + " " + actionKey);
            models.add(model);
            return true;
        }

        @Override
        public boolean isOpen() {
            return transportOpen;
        }

        @Override
        public void alertSubscription(enumAlertType type, boolean receive, modelKeyPrivateUser keys) {
            subscriptions.add(type + "=" + receive);
        }

        @Override
        public long retryAfterMs() {
            return retryAfterMs;
        }

        /** The listener of the last stream opened. */
        streamListener last() {
            return connections.get(connections.size() - 1);
        }
    }

    /** A host that keeps the open flag and the keys, and records the rest. */
    static final class Host implements TempleSession.Host {
        final List<String> calls = new ArrayList<>();
        final Set<String> readyGroups = new HashSet<>();
        @Nullable String account = "u-1";
        @Nullable String device = "d-1";
        boolean open;
        @Nullable modelKeyPrivateUser keys;
        boolean serviceListening = true;
        boolean bubbleListening = true;
        boolean refuseService;
        int threadDepth;
        @Nullable Runnable onClosing;

        @Override
        public @Nullable String account() {
            return account;
        }

        @Override
        public @Nullable String device() {
            return device;
        }

        @Override
        public String version() {
            return "200-9";
        }

        @Override
        public boolean streamOpen() {
            return open;
        }

        @Override
        public void streamOpen(boolean open) {
            this.open = open;
        }

        @Override
        public @Nullable modelKeyPrivateUser keys() {
            return keys;
        }

        @Override
        public void keys(@Nullable modelKeyPrivateUser keys) {
            this.keys = keys;
        }

        @Override
        public boolean serviceListening() {
            return serviceListening;
        }

        @Override
        public void startService() {
            calls.add("startService");
            if (refuseService) throw new IllegalStateException("background start not allowed");
        }

        @Override
        public boolean bubbleListening() {
            return bubbleListening;
        }

        @Override
        public void opened() {
            calls.add("opened");
        }

        @Override
        public void keysArrived(boolean renewal) {
            calls.add("keysArrived " + renewal);
        }

        @Override
        public void established(boolean restoreGroups) {
            calls.add("established " + restoreGroups);
        }

        @Override
        public void ended(enumWs flag) {
            calls.add("ended " + flag);
        }

        @Override
        public void closing() {
            calls.add("closing");
            if (onClosing != null) onClosing.run();
        }

        @Override
        public void closed() {
            calls.add("closed");
        }

        @Override
        public void capacityRefused(@Nullable String reason) {
            calls.add("capacity " + reason);
        }

        @Override
        public void obsolete() {
            calls.add("obsolete");
        }

        @Override
        public void sessionLost() {
            calls.add("sessionLost");
        }

        @Override
        public void keysRefused(boolean tell) {
            calls.add("keysRefused " + tell);
        }

        @Override
        public boolean groupReady(String idGroup) {
            return readyGroups.contains(idGroup);
        }

        @Override
        public void onStreamThread(boolean entering) {
            threadDepth += entering ? 1 : -1;
        }
    }

    /** A reconnection that records the calls and answers what the scenario sets. */
    static final class Reconnect implements Reconnection {
        final List<String> calls = new ArrayList<>();
        @Nullable Runnable attempt;
        boolean wanted = true;
        boolean announce = true;
        int attempts;
        Recovery recovery = new Recovery(false, false);

        @Override
        public Recovery established() {
            calls.add("established");
            return recovery;
        }

        @Override
        public void stop() {
            calls.add("stop");
        }

        @Override
        public void manualStart() {
            calls.add("manualStart");
        }

        @Override
        public void restart(boolean restoreWithStream) {
            calls.add("restart " + restoreWithStream);
        }

        @Override
        public boolean lost(boolean restoreWithStream) {
            calls.add("lost " + restoreWithStream);
            return wanted;
        }

        @Override
        public void refusedForNow(boolean restoreWithStream) {
            calls.add("refusedForNow " + restoreWithStream);
        }

        @Override
        public void serverAway(long retryAfterMs, boolean restoreWithStream) {
            calls.add("serverAway " + retryAfterMs);
        }

        @Override
        public boolean claimAnnouncement() {
            final boolean first = announce;
            announce = false;
            return first;
        }

        @Override
        public void giveUp() {
            calls.add("giveUp");
        }

        @Override
        public void networkBack() {
            calls.add("networkBack");
        }

        @Override
        public int attempts() {
            return attempts;
        }
    }

    /** Session keys with every functional key set. */
    static modelKeyPrivateUser keys() {
        final modelKeyPrivateUser keys = new modelKeyPrivateUser();
        keys.setKeyGroup("kg");
        keys.setKeySignal("ks");
        keys.setKeyUpdate("ku");
        keys.setKeyRegisteredUser("kr");
        keys.setKeyDisconnectGroup("kd");
        return keys;
    }
}
