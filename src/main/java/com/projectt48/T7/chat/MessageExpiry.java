package com.projectt48.T7.chat;

import com.projectt48.T6.model.modelMessageGroup;
import com.projectt48.T7.host.Clock;
import com.projectt48.T7.internal.chat.MessageTimer;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * Says whether a message passed its display time. The time depends on the author (their circle): the host gives the
 * rule of an author ({@link Rules}), the clock gives the time.
 *
 * <p>The times kept are read from the stream's threads as from the display: thread-safe. Only established times are
 * kept ({@link Limit#resolved}): the time of a profile not known yet is the default one, and keeping it would freeze it;
 * it serves a few seconds, the time the profile comes.
 *
 * <p>T8 {@code MessageExpiry} before phase 2 of HiF T8-VERS-T7.md.
 */
public interface MessageExpiry {

    /**
     * The display time of an author, and whether it rests on an established rule.
     *
     * @param displayMs the display time, in milliseconds; {@link Long#MAX_VALUE} for no limit
     * @param resolved  false when the profile or the circles are still missing: the time is the default one and must
     *                  not be kept
     */
    record Limit(long displayMs, boolean resolved) {
    }

    /** Where the rule of an author is found. */
    @FunctionalInterface
    interface Rules {
        Limit limitOf(@Nullable String idUser);
    }

    static MessageExpiry create(Rules rules, Clock clock) {
        return new MessageTimer(rules, clock::now);
    }

    /**
     * HiF announced that display times changed (alert {@code circleChange}): every time kept, in every screen, is asked
     * again. Changes are rare: forgetting everything costs little.
     */
    static void rulesChanged() {
        MessageTimer.rulesChanged();
    }

    /** True when the message, dated {@code date}, passed the display time of its author. */
    boolean isObsolete(long date, @Nullable String idUser);

    /**
     * The time left to the message before it passes its display time: negative when it did, {@link Long#MAX_VALUE}
     * when its time has no limit. A row's timer is set on it instead of checking every second.
     */
    long remainingMs(long date, @Nullable String idUser);

    /** Sets again the obsolete state of each message of the list, under its lock (the stream's threads write it). */
    void refresh(@Nullable List<modelMessageGroup> messages);

    /** Forgets the time of this author: the next one is asked again. Called when their rule changes (circle bought). */
    void invalidate(@Nullable String idUser);

    /** Forgets every time (logout). */
    void clear();
}
