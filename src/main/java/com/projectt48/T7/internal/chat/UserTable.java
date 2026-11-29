package com.projectt48.T7.internal.chat;

import com.projectt48.T6.model.modelUserWs;
import com.projectt48.T7.chat.UserDirectory;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;

/**
 * The {@link UserDirectory} filled by a stream.
 *
 * <ul>
 *   <li>the profiles and the times of the requests are in two {@link ConcurrentHashMap}s: a reading never blocks;</li>
 *   <li>waiting for an answer sleeps on one monitor, at most {@link #WAIT_MS} ms; {@link #put} and {@link #putAll}
 *       wake it (one monitor for every profile: a wake too many costs one more test to each sleeper);</li>
 *   <li>a thread never sleeps when it is the display's (it would freeze the screen) or the stream's (it would keep the
 *       answer from coming, since it is the one receiving it).</li>
 * </ul>
 */
public final class UserTable implements UserDirectory {

    /** How long a caller allowed to wait does before returning without the profile: an unknown one never answers. */
    static final long WAIT_MS = 5000L;

    /** Within this time, a request sent for a profile is not sent again (a screen redrawn would ask each time). */
    static final long REPEAT_MS = 5000L;

    private final ConcurrentHashMap<String, modelUserWs> users = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Long> requestedAt = new ConcurrentHashMap<>();
    private final Object monitor = new Object();
    /** True on the thread that delivers the stream's events: it must never wait for an answer only it can receive. */
    private final ThreadLocal<Boolean> onSocketThread = ThreadLocal.withInitial(() -> false);
    private final Requester requester;
    private final BooleanSupplier onUiThread;
    private final LongSupplier clockMs;
    private final long waitMs;
    private final long repeatMs;

    public UserTable(Requester requester, BooleanSupplier onUiThread) {
        this(requester, onUiThread, () -> System.nanoTime() / 1_000_000L, WAIT_MS, REPEAT_MS);
    }

    /**
     * @param clockMs  the time, in milliseconds, that dates the requests
     * @param waitMs   the longest wait for an answer
     * @param repeatMs the time within which a request is not sent again
     */
    UserTable(Requester requester, BooleanSupplier onUiThread, LongSupplier clockMs, long waitMs, long repeatMs) {
        this.requester = requester;
        this.onUiThread = onUiThread;
        this.clockMs = clockMs;
        this.waitMs = waitMs;
        this.repeatMs = repeatMs;
    }

    @Override
    public @Nullable modelUserWs peek(@Nullable String idUser) {
        return idUser == null ? null : users.get(idUser);
    }

    @Override
    public @Nullable modelUserWs await(@Nullable String idUser) {
        if (idUser == null) return null;
        if (!users.containsKey(idUser)) {
            final ArrayList<String> idUsers = new ArrayList<>();
            idUsers.add(idUser);
            request(idUsers);
        }
        return users.get(idUser);
    }

    @Override
    public void request(Collection<String> idUsers) {
        final ArrayList<String> missing = new ArrayList<>();
        for (String id : idUsers) {
            if (id != null && !users.containsKey(id) && !missing.contains(id)) missing.add(id);
        }
        if (missing.isEmpty()) return;
        if (!requester.canRequest()) return;
        final long now = clockMs.getAsLong();
        final ArrayList<String> toRequest = new ArrayList<>();
        for (String id : missing) {
            final Long previous = requestedAt.get(id);
            if (previous == null || now - previous >= repeatMs) {
                requestedAt.put(id, now);
                toRequest.add(id);
            }
        }
        if (!toRequest.isEmpty()) requester.send(toRequest);
        if (mustNotBlock()) return;
        final long deadline = System.nanoTime() + waitMs * 1_000_000L;
        synchronized (monitor) {
            while (!users.keySet().containsAll(missing)) {
                final long left = (deadline - System.nanoTime()) / 1_000_000L;
                if (left <= 0) break;
                try {
                    monitor.wait(left);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
        }
    }

    private boolean mustNotBlock() {
        return onUiThread.getAsBoolean() || onSocketThread.get();
    }

    @Override
    public void setOnSocketThread(boolean on) {
        onSocketThread.set(on);
    }

    @Override
    public void put(@Nullable String idUser, @Nullable modelUserWs user) {
        if (idUser == null || user == null) return;
        users.put(idUser, user);
        requestedAt.remove(idUser);
        wakeWaiters();
    }

    @Override
    public void putAll(Collection<modelUserWs> received) {
        for (modelUserWs userWs : received) {
            if (userWs == null || userWs.getIdUser() == null) continue;
            users.put(userWs.getIdUser(), userWs);
            requestedAt.remove(userWs.getIdUser());
        }
        wakeWaiters();
    }

    @Override
    public Collection<modelUserWs> known() {
        return new ArrayList<>(users.values());
    }

    @Override
    public void clear() {
        users.clear();
        requestedAt.clear();
        wakeWaiters();
    }

    private void wakeWaiters() {
        synchronized (monitor) {
            monitor.notifyAll();
        }
    }
}
