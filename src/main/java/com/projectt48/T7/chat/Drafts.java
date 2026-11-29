package com.projectt48.T7.chat;

import com.projectt48.T7.host.Clock;
import com.projectt48.T7.internal.chat.DraftKeeper;
import org.jspecify.annotations.Nullable;

import java.util.concurrent.Executor;
import java.util.function.BooleanSupplier;

/**
 * The text the user began to write, per group: found again on coming back to the group and, when the setting « Partager
 * mes brouillons entre mes appareils » is on (by default), on the account's other devices (defect D15 of the tests of
 * 2026-11-25, owner's decision in HiF IL-ECRIT.md §6).
 *
 * <p>A draft is the whole text of the field at the moment it changed, not the rest of the previous one. Its key is the
 * group under its Temple's address ({@link TempleKey#of}). One for the whole client: every chat pane reads the same
 * drafts, and a draft received for a group not shown waits there. Kept in memory only.
 *
 * <h2>The draft of another device</h2>
 * The account's other devices send their text as they type ({@link #remote}). The last text wins, with one guard: a
 * field where the user typed in the last {@link #LOCAL_GUARD_MS} is not overwritten under their fingers; the text
 * received is applied once the field has been idle that long, unless the user typed again meanwhile (their text, sent
 * after, is then the last). A message sent from another device clears the draft the same way; a message sent from this
 * one does not touch the draft typed here since ({@link #sentHere}).
 *
 * <p>Nothing of this leaves the device but through the stream frames of the field; nothing is logged.
 *
 * <p>T8 {@code DraftStore} before phase 2 of HiF T8-VERS-T7.md.
 */
public interface Drafts {

    /** A field where the user typed this recently is not overwritten by the draft of another device. */
    long LOCAL_GUARD_MS = 3_000;

    /** Hears a draft received from another device once applied; called on {@code main}. */
    @FunctionalInterface
    interface Listener {
        void draftChanged(String key, String text);
    }

    /**
     * @param sharing the setting « Partager mes brouillons entre mes appareils », read at each draft received
     * @param clock   waits for a field to be idle before applying a draft held back
     * @param main    where the listeners are called (the host's display thread)
     */
    static Drafts create(BooleanSupplier sharing, Clock clock, Executor main) {
        return new DraftKeeper(sharing, clock, main);
    }

    /** True when the drafts are shared between the account's devices (the setting, on by default). */
    boolean sharing();

    void addListener(Listener listener);

    void removeListener(Listener listener);

    /** Keeps the field's text as the group's draft: the user typed it, now. A draft of another device held back is dropped. */
    void keep(String key, @Nullable CharSequence text, long now);

    /** The group's draft, or an empty text when there is none. */
    String draftOf(@Nullable String key);

    /** The message left: the group has no draft any more. */
    void discard(String key);

    /** The group no longer exists: neither does its draft. */
    void forget(@Nullable String key);

    /** A message leaves this device: its echo from HiF is not a message of another device. */
    void sentHere(@Nullable String idMessage);

    /** True for a message this device sent. */
    boolean wasSentHere(@Nullable String idMessage);

    /**
     * The draft of another device of the account (an empty text erases it): applied now, or held back while the user
     * types here ({@link #LOCAL_GUARD_MS}). Nothing when the drafts are not shared.
     */
    void remote(String key, String text, long now);
}
