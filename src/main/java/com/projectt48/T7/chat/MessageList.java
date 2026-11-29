package com.projectt48.T7.chat;

import com.projectt48.T6.model.modelMessageGroup;
import com.projectt48.T7.internal.chat.MessageRules;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * The rules of the message list of a group: what comes in, what replaces what, what goes out. The host's list adapter
 * only says to its screen the changes the list reports.
 *
 * <h2>The list</h2>
 * It belongs to the group (the stream, the service and the screen read and write it), not to these rules: each one
 * takes the list, locks it like the other writers, and returns the {@link MessageChange}s the screen must learn, in
 * order. A message is a row; a {@code null} row is the waiting row of a reload, at the top.
 *
 * <h2>The Murmur is not a row</h2>
 * An announcement of typing and its end never enter the list (defect D15 of the tests of 2026-11-25, HiF IL-ECRIT.md
 * §6): the typists of a group are on the {@link MurmurBoard}, shown as one line under the list.
 *
 * <p>T8 {@code MessageListModel} before phase 2 of HiF T8-VERS-T7.md.
 */
public interface MessageList {

    /**
     * The message at this position; {@code null} for the waiting row and for a position out of the list: it shortens
     * under the lock of another thread, and the position may have outlived it (AD-55).
     */
    static @Nullable modelMessageGroup itemAt(List<modelMessageGroup> list, int position) {
        return MessageRules.itemAt(list, position);
    }

    /** The position of the message, or -1 when the list does not hold it (AD-54). */
    static int indexOf(List<modelMessageGroup> list, @Nullable String idMessage) {
        return MessageRules.indexOf(list, idMessage);
    }

    /**
     * Adds loaded messages: the older ones at the top ({@code reverseOrder}), or after. The waiting row goes when what
     * it waited for comes, and a message already in the list does not come in twice (the stream sends again after a
     * reconnection, and the server gives every message of the group). A message without id always comes in. The new
     * ones are sorted by date, stably.
     */
    static List<MessageChange> addAll(List<modelMessageGroup> list, List<modelMessageGroup> incoming,
                                      boolean reverseOrder) {
        return MessageRules.addAll(list, incoming, reverseOrder);
    }

    /**
     * Brings the shown group up to date with what the server says after the stream resumed: the messages that came
     * during the cut are added after, by date, and the shown ones take what the server knows newer (points never go
     * down, updates never go back, a vote of the caller stays). A message deleted during the cut is not removed: the
     * stream announces deletions.
     *
     * @return the redrawn rows first, then the insertion after: the positions of the first do not move
     */
    static List<MessageChange> resume(List<modelMessageGroup> list, List<modelMessageGroup> received) {
        return MessageRules.resume(list, received);
    }

    /** Files a message of the stream, at the top ({@code reverseOrder}) or after. A typing frame is not a row (D15). */
    static List<MessageChange> insert(List<modelMessageGroup> list, modelMessageGroup message, boolean reverseOrder) {
        return MessageRules.insert(list, message, reverseOrder);
    }

    /** Removes the message of this id: its author deleted it. An id the list does not hold changes nothing. */
    static List<MessageChange> removeMessage(List<modelMessageGroup> list, @Nullable String idMessage) {
        return MessageRules.removeMessage(list, idMessage);
    }

    /**
     * Marks the message of this id obsolete, unless it is already: its display time is over. Touches nothing else of
     * the list, in particular not the waiting of a reload (AD-61).
     */
    static List<MessageChange> markObsolete(List<modelMessageGroup> list, @Nullable String idMessage) {
        return MessageRules.markObsolete(list, idMessage);
    }

    /** Puts the waiting row of a reload at the top; one row, even if scrolling asks again before the first ends. */
    static List<MessageChange> addWaitRow(List<modelMessageGroup> list) {
        return MessageRules.addWaitRow(list);
    }

    /** Removes the waiting row ({@link #addAll} removes it when the messages come; this covers a failed load). */
    static List<MessageChange> removeWaitRow(List<modelMessageGroup> list) {
        return MessageRules.removeWaitRow(list);
    }
}
