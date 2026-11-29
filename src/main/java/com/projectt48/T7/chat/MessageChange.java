package com.projectt48.T7.chat;

/**
 * What the list on screen must learn from a change of the message list of a group ({@link MessageList}): the host's
 * list adapter only says it.
 *
 * <p>T8 {@code MessageListModel.Change} before phase 2 of HiF T8-VERS-T7.md.
 */
public record MessageChange(Kind kind, int position, int count) {

    public enum Kind {
        /** {@code count} rows appeared from {@code position}. */
        INSERTED,
        /**
         * The message at {@code position} is gone. The rows after it are to redraw: their avatar depends on the message
         * before.
         */
        REMOVED,
        /**
         * The waiting row of a reload, at {@code position}, is gone. The messages after it had no message before and
         * have none now.
         */
        WAIT_ROW_REMOVED,
        /** The row at {@code position} shows another content, or depends on a neighbour that changed. */
        CHANGED,
        /**
         * The message at {@code position} is the same, with newer points or text (the stream resumed): only its count
         * and its text are rewritten. Redrawn whole, a row with media remade its players, and the video being watched
         * stopped at each reconnection.
         */
        REFRESHED
    }

    @Override
    public String toString() {
        return kind + "(" + position + (count != 1 ? ", " + count : "") + ")";
    }
}
