package com.projectt48.T7.internal.chat;

import com.projectt48.T6.model.modelMessageGroup;
import com.projectt48.T7.chat.MessageExpiry;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.LongSupplier;

/**
 * The {@link MessageExpiry} of one screen.
 *
 * <p>The generation is shared by every screen of the process: a change of rules announced by HiF makes each one forget
 * its times. It stays static until the TempleSession of phase 3 holds it (HiF T8-VERS-T7.md).
 */
public final class MessageTimer implements MessageExpiry {

    /** Raised at each change of rules announced by HiF: each timer then forgets the times it kept. */
    private static final AtomicLong GENERATION = new AtomicLong();

    /**
     * How long a time not established (profile not there yet, time HiF did not say) serves before it is asked again.
     * Without it, each row shown asked again every second, and the asking read the circle's preferences from disk, on
     * the display thread.
     */
    static final long UNRESOLVED_TTL_MS = 5_000L;

    private final ConcurrentHashMap<String, Long> limits = new ConcurrentHashMap<>();
    /** The times not established and when they were asked: {@code {time, asked at}}. */
    private final ConcurrentHashMap<String, long[]> unresolved = new ConcurrentHashMap<>();
    private final AtomicLong seenGeneration = new AtomicLong(GENERATION.get());
    private final Rules rules;
    private final LongSupplier clock;

    public MessageTimer(Rules rules, LongSupplier clock) {
        this.rules = rules;
        this.clock = clock;
    }

    public static void rulesChanged() {
        GENERATION.incrementAndGet();
    }

    @Override
    public boolean isObsolete(long date, @Nullable String idUser) {
        return remainingMs(date, idUser) < 0;
    }

    @Override
    public long remainingMs(long date, @Nullable String idUser) {
        final long generation = GENERATION.get();
        if (seenGeneration.getAndSet(generation) != generation) {
            limits.clear();
            unresolved.clear();
        }
        final long now = clock.getAsLong();
        final long limit = limitOf(idUser, now);
        if (limit == Long.MAX_VALUE) return Long.MAX_VALUE;
        return limit - (now - date);
    }

    private long limitOf(@Nullable String idUser, long now) {
        if (idUser == null) return rules.limitOf(null).displayMs();
        final Long known = limits.get(idUser);
        if (known != null) return known;
        final long[] pending = unresolved.get(idUser);
        if (pending != null && now - pending[1] >= 0 && now - pending[1] < UNRESOLVED_TTL_MS) return pending[0];
        final Limit rule = rules.limitOf(idUser);
        // a profile not known yet gives the default rule: keeping it would freeze it; it serves a few seconds only
        if (rule.resolved()) {
            limits.put(idUser, rule.displayMs());
            unresolved.remove(idUser);
        } else {
            unresolved.put(idUser, new long[]{rule.displayMs(), now});
        }
        return rule.displayMs();
    }

    @Override
    public void refresh(@Nullable List<modelMessageGroup> messages) {
        if (messages == null) return;
        synchronized (messages) {
            for (modelMessageGroup message : messages) {
                if (message != null) message.setObsolete(isObsolete(message.getDate(), message.getIdUser()));
            }
        }
    }

    @Override
    public void invalidate(@Nullable String idUser) {
        if (idUser == null) return;
        limits.remove(idUser);
        unresolved.remove(idUser);
    }

    @Override
    public void clear() {
        limits.clear();
        unresolved.clear();
    }
}
