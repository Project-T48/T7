package com.projectt48.T7.chat;

import com.projectt48.T7.internal.chat.MurmurTable;

import java.util.List;

/**
 * Who murmurs (« il écrit »), per group of each Temple (defect D15 of the tests of 2026-11-25, owner's decision in HiF
 * IL-ECRIT.md §6): one line per group, naming everyone typing there.
 *
 * <p>The board belongs to no message list: a group not shown keeps its typists, and its line is there when it opens.
 * The account itself is a typist like the others when it types on another device (its frames come from HiF only to
 * its other devices).
 *
 * <p>A typist not heard again for {@link #MAX_AGE_MS} goes (its end may never come: application killed, stream cut);
 * the author repeats the announcement every {@link Murmur#REFRESH_MS} while typing. Any thread.
 *
 * <p>T8 {@code TypingBoard} before phase 2 of HiF T8-VERS-T7.md.
 */
public interface MurmurBoard {

    /** The longest a typist stays without news (owner, 2026-11-24: one minute). */
    long MAX_AGE_MS = 60_000;

    /** Hears the changes of the board: a typist came or went in a group. Called on the thread of the change. */
    @FunctionalInterface
    interface Listener {
        void murmurChanged(String server, String idGroup);
    }

    /** An empty board, one for the whole client. */
    static MurmurBoard create() {
        return new MurmurTable();
    }

    void addListener(Listener listener);

    void removeListener(Listener listener);

    /**
     * An announcement of {@code idUser} in a group.
     *
     * @return true when it begins a typing (it was not typing there, or not heard for {@link #MAX_AGE_MS}): the
     * notification « X écrit dans G » is shown once per typing, not once per frame
     */
    boolean heard(String server, String idGroup, String idUser, long now);

    /** The typing of {@code idUser} in a group is over: its end, or its message, came. */
    void ended(String server, String idGroup, String idUser);

    /** The typists of a group, in the order they began; those not heard for {@link #MAX_AGE_MS} are dropped. */
    List<String> typists(String server, String idGroup, long now);

    /** {@code idUser} left the stream of a Temple, or a group there: it types nowhere there any more. */
    void removeAuthor(String server, String idUser);

    /** The stream of a Temple closed: nothing heard there is known any more. */
    void clearServer(String server);
}
