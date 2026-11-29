package com.projectt48.T7.internal.chat;

import com.google.gson.reflect.TypeToken;
import com.projectt48.T7.chat.Limbo;
import com.projectt48.T7.chat.LimboText;
import com.projectt48.T7.host.Journal;
import com.projectt48.T7.host.Store;
import com.projectt48.T7.internal.host.Journals;
import com.projectt48.T7.internal.host.Stored;
import org.jspecify.annotations.Nullable;

import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;
import java.util.function.Supplier;

/**
 * The queue of one Temple, behind {@link Limbo#create} (T8's {@code Outbox} before HiF T8-VERS-T7.md, phase 2).
 *
 * <p>Each text keeps its id and date: sending it again after a lost answer records the same message once (HiF
 * {@code MessageRecord}). Every store access and every call to HiF runs on the worker; the listeners on main.
 */
public final class LimboKeeper implements Limbo {

    static final String TAG = "T7-limbo";

    private final Stored<List<LimboFile>> stored;
    private final Journal journal;
    private final Sender sender;
    private final Relay relay;
    private final Supplier<@Nullable String> currentUser;
    private final Executor worker;
    private final Executor main;
    private final Object lock = new Object();
    private final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<>();
    /** The queue as last read or written: what the screen counts, without touching the store. */
    private volatile List<LimboText> snapshot = Collections.emptyList();

    public LimboKeeper(Store store, Journal journal, Sender sender, Relay relay, Supplier<@Nullable String> currentUser,
                       Executor worker, Executor main) {
        this.stored = Stored.of(store, STORE_KEY, new TypeToken<List<LimboFile>>() {
        }.getType(), journal);
        this.journal = journal;
        this.sender = sender;
        this.relay = relay;
        this.currentUser = currentUser;
        this.worker = worker;
        this.main = main;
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
    public void refresh() {
        worker.execute(() -> {
            synchronized (lock) {
                load();
            }
            changed();
        });
    }

    @Override
    public void send(LimboText text) {
        worker.execute(() -> {
            synchronized (lock) {
                final LimboQueue queue = load();
                queue.add(text);
                save(queue);
            }
            changed();
            drain(text.idGroup());
        });
    }

    @Override
    public void flushAll() {
        worker.execute(() -> {
            final String user = currentUser.get();
            if (user == null) return;
            final List<String> groups;
            synchronized (lock) {
                groups = load().groups(user);
            }
            for (String idGroup : groups) drain(idGroup);
        });
    }

    @Override
    public void retry(String idGroup) {
        worker.execute(() -> drain(idGroup));
    }

    @Override
    public void discard(String idGroup) {
        worker.execute(() -> {
            final String user = currentUser.get();
            if (user == null) return;
            final int dropped;
            synchronized (lock) {
                final LimboQueue queue = load();
                dropped = queue.removeGroup(idGroup, user);
                if (dropped > 0) save(queue);
            }
            if (dropped > 0) Journals.info(journal, TAG, dropped + " text(s) given up in a group, asked by the person");
            changed();
        });
    }

    @Override
    public int pending(@Nullable String idGroup) {
        return LimboQueue.count(snapshot, idGroup, currentUser.get());
    }

    @Override
    public List<String> pendingWords(@Nullable String idGroup) {
        return LimboQueue.words(snapshot, idGroup, currentUser.get());
    }

    /** On the worker: sends the group's texts one by one until none is left or one must wait. */
    private void drain(String idGroup) {
        final String user = currentUser.get();
        // nobody logged in: nothing can be sent, and the logout erased the store
        if (user == null) return;
        // a text whose removal could not be written comes back first: it is not sent twice in one round
        final Set<String> done = new HashSet<>();
        while (true) {
            final LimboText next;
            synchronized (lock) {
                final LimboQueue queue = load();
                if (queue.keepOnly(user)) save(queue);
                next = queue.next(idGroup, user);
            }
            if (next == null || !done.add(next.idMessage())) return;
            final Answer answer = sender.record(next);
            final Outcome outcome = LimboRule.of(answer.recorded(), answer.reason());
            // the first that must wait stops the group: a newer text does not pass an older one
            if (outcome == Outcome.WAIT) {
                Journals.info(journal, TAG, "a text waits: " + answer.reason());
                return;
            }
            synchronized (lock) {
                final LimboQueue queue = load();
                if (queue.remove(next.idMessage())) save(queue);
            }
            // the members connected see it now, if they did not when it was written
            if (outcome == Outcome.SENT && !next.relayed()) relay.relay(next);
            changed();
            if (outcome == Outcome.REFUSED) {
                Journals.warn(journal, TAG, "a text is refused for good: " + answer.reason(), null);
                refused(next.idGroup(), answer.reason());
            }
        }
    }

    /** Reads the store; what it holds becomes what the screen counts. */
    private LimboQueue load() {
        final LimboQueue queue = new LimboQueue(stored.load());
        snapshot = queue.entries();
        return queue;
    }

    /** An empty queue removes the entry from the store. */
    private void save(LimboQueue queue) {
        final List<LimboText> entries = queue.entries();
        if (entries.isEmpty()) stored.remove();
        else stored.save(queue.files());
        snapshot = entries;
    }

    private void changed() {
        main.execute(() -> {
            for (Listener listener : listeners) listener.onLimboChanged();
        });
    }

    private void refused(String idGroup, @Nullable String reason) {
        main.execute(() -> {
            for (Listener listener : listeners) listener.onRefused(idGroup, reason);
        });
    }
}
