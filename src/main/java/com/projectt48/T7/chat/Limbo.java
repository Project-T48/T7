package com.projectt48.T7.chat;

import com.projectt48.T7.host.Journal;
import com.projectt48.T7.host.Store;
import com.projectt48.T7.internal.chat.LimboKeeper;
import com.projectt48.T7.internal.chat.LimboRule;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.concurrent.Executor;
import java.util.function.Supplier;

/**
 * Limbo, the offline send queue (owner, 2026-11-16; HiF LEXIQUE.md): a text written while HiF cannot record it is
 * kept, and sent again when the groups come back on the stream, when another text leaves in the same group, or when
 * the person asks. It is lost only if HiF refuses it for good (said on screen) or the account logs out.
 *
 * <p>A group's texts leave one after the other, in the order they were written; the first that must wait stops its
 * group, not the others. Everything that reads or writes the store, or calls HiF, runs on {@code worker} (one
 * thread); the listeners are called on {@code main}.
 */
public interface Limbo {

    /** The key of the queue in the host's {@link Store}: a JSON list of texts, removed when empty. */
    String STORE_KEY = "limbo";

    /** What a screen learns: the count changed, or a text was refused for good. Called on {@code main}. */
    interface Listener {
        void onLimboChanged();

        void onRefused(String idGroup, @Nullable String reason);
    }

    /** HiF's answer to {@code insertMessage}. */
    record Answer(boolean recorded, @Nullable String reason) {
    }

    /** Records a text on HiF; blocks (called on the worker). */
    interface Sender {
        Answer record(LimboText text);
    }

    /** Relays a text on the stream; {@code false} when it cannot leave now. */
    interface Relay {
        boolean relay(LimboText text);
    }

    /** What an answer of HiF means for a waiting text. */
    enum Outcome {
        /** Recorded (now, or by an earlier attempt whose answer was lost). */
        SENT,
        /** Kept: sent again at the next occasion, after nothing newer of the same group. */
        WAIT,
        /** Dropped and said: HiF will not record it. */
        REFUSED
    }

    /**
     * The rule of an answer: only a failure that can pass is waited out (the network, the server, the session, an
     * obsolete client); a refusal of the message itself or an unknown reason is final.
     */
    static Outcome outcome(boolean recorded, @Nullable String reason) {
        return LimboRule.of(recorded, reason);
    }

    /**
     * The queue of one Temple.
     *
     * @param store       where the queue is kept, under {@link #STORE_KEY}
     * @param currentUser the account logged in, {@code null} when nobody is
     */
    static Limbo create(Store store, Journal journal, Sender sender, Relay relay, Supplier<@Nullable String> currentUser,
                        Executor worker, Executor main) {
        return new LimboKeeper(store, journal, sender, relay, currentUser, worker, main);
    }

    void addListener(Listener listener);

    void removeListener(Listener listener);

    /** Reads the store again (a screen opens) and tells the listeners. */
    void refresh();

    /** Keeps the text, then sends the group's texts in order, this one last. */
    void send(LimboText text);

    /** Sends every group's texts (the groups are back on the stream). */
    void flushAll();

    /** Sends the group's texts now (asked by the person). */
    void retry(String idGroup);

    /** Gives up the group's texts (asked by the person). */
    void discard(String idGroup);

    /** How many texts of the account wait in the group (from the last reading: no store access). */
    int pending(@Nullable String idGroup);

    /** The words of the texts of the account waiting in the group, oldest first. */
    List<String> pendingWords(@Nullable String idGroup);
}
