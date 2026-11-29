package com.projectt48.T7.internal.chat;

import com.projectt48.T7.chat.Drafts;
import com.projectt48.T7.host.Clock;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;
import java.util.function.BooleanSupplier;

/** The {@link Drafts} of the client, in memory. */
public final class DraftKeeper implements Drafts {

    /** How many ids of messages sent here are remembered. */
    private static final int SENT_REMEMBERED = 64;

    private final BooleanSupplier sharing;
    private final Clock clock;
    private final Executor main;

    private final Map<String, String> drafts = new HashMap<>();
    /** When the user last typed in each field. */
    private final Map<String, Long> localEdits = new HashMap<>();
    /** A draft received while the user was typing, applied once the field is idle. */
    private final Map<String, String> held = new HashMap<>();
    /** The ids of the last messages sent from this device: their echo does not clear the draft typed since. */
    private final Map<String, Boolean> sentHere = new LinkedHashMap<>() {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Boolean> eldest) {
            return size() > SENT_REMEMBERED;
        }
    };
    private final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<>();

    public DraftKeeper(BooleanSupplier sharing, Clock clock, Executor main) {
        this.sharing = sharing;
        this.clock = clock;
        this.main = main;
    }

    @Override
    public boolean sharing() {
        return sharing.getAsBoolean();
    }

    @Override
    public void addListener(Listener listener) {
        listeners.addIfAbsent(listener);
    }

    @Override
    public void removeListener(Listener listener) {
        listeners.remove(listener);
    }

    @Override
    public synchronized void keep(String key, @Nullable CharSequence text, long now) {
        drafts.put(key, text != null ? text.toString() : "");
        localEdits.put(key, now);
        held.remove(key);
    }

    @Override
    public synchronized String draftOf(@Nullable String key) {
        final String draft = key != null ? drafts.get(key) : null;
        return draft != null ? draft : "";
    }

    @Override
    public synchronized void discard(String key) {
        drafts.put(key, "");
        held.remove(key);
    }

    @Override
    public synchronized void forget(@Nullable String key) {
        if (key == null) return;
        drafts.remove(key);
        localEdits.remove(key);
        held.remove(key);
    }

    @Override
    public synchronized void sentHere(@Nullable String idMessage) {
        if (idMessage != null) sentHere.put(idMessage, Boolean.TRUE);
    }

    @Override
    public synchronized boolean wasSentHere(@Nullable String idMessage) {
        return idMessage != null && sentHere.containsKey(idMessage);
    }

    @Override
    public void remote(String key, String text, long now) {
        if (!sharing()) return;
        final long wait;
        synchronized (this) {
            wait = idleIn(key, now);
            if (wait > 0) {
                held.put(key, text);
            } else {
                held.remove(key);
                if (text.equals(drafts.get(key)) || (text.isEmpty() && !drafts.containsKey(key))) return;
                drafts.put(key, text);
            }
        }
        if (wait > 0) clock.schedule(() -> applyHeld(key, clock.now()), wait);
        else changed(key, text);
    }

    /** Applies the draft held back for {@code key} once its field is idle; waits again while the user types. */
    void applyHeld(String key, long now) {
        final String text;
        final long wait;
        synchronized (this) {
            text = held.get(key);
            if (text == null) return;
            wait = idleIn(key, now);
            if (wait <= 0) {
                held.remove(key);
                drafts.put(key, text);
            }
        }
        if (wait > 0) clock.schedule(() -> applyHeld(key, clock.now()), wait);
        else changed(key, text);
    }

    /** How long until the field of {@code key} has been idle {@link #LOCAL_GUARD_MS}; 0 when it is. */
    private long idleIn(String key, long now) {
        final Long typed = localEdits.get(key);
        return typed == null ? 0 : Math.max(0, typed + LOCAL_GUARD_MS - now);
    }

    private void changed(String key, String text) {
        main.execute(() -> {
            for (Listener listener : listeners) listener.draftChanged(key, text);
        });
    }
}
