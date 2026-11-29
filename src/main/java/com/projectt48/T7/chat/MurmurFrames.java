package com.projectt48.T7.chat;

import com.projectt48.T6.enums.enumWs;
import com.projectt48.T6.model.modelMessageGroup;
import com.projectt48.T7.host.Clock;
import com.projectt48.T7.host.Journal;
import com.projectt48.T7.internal.chat.MurmurWire;
import org.jspecify.annotations.Nullable;

/**
 * What the stream of a Temple says about typing (defect D15 of the tests of 2026-11-25, HiF IL-ECRIT.md §6), for the
 * Sanctuary and the favourite Temples alike: the frames go to the {@link MurmurBoard}, the drafts of the account's other
 * devices to the {@link Drafts}. The message list never sees a typing frame.
 *
 * <p>A typing frame carries the draft as its single update ({@code updates[0].newMessage}): HiF gives it only to the
 * author's own devices, and a frame without update says nothing about the draft. The text is never journaled; the
 * lines go under {@link #TAG}.
 *
 * <p>T8 {@code TypingFrames} before phase 2 of HiF T8-VERS-T7.md.
 */
public interface MurmurFrames {

    /** The journal tag of the Murmur: the one T8 used, so one Logcat filter shows what is sent and what is received. */
    String TAG = "T8Typing";

    static MurmurFrames create(MurmurBoard board, Drafts drafts, Clock clock, Journal journal) {
        return new MurmurWire(board, drafts, clock, journal);
    }

    /**
     * An announcement or an end of typing from the stream of the Temple at {@code server}.
     *
     * @param ownId the account's id on that Temple
     * @return true when someone other than the account begins typing: the notification is shown then, once per typing
     */
    boolean received(String server, @Nullable String ownId, enumWs flag, modelMessageGroup frame);

    /**
     * A message from the stream of the Temple at {@code server}: it ends its author's typing in its group, and a message
     * of the account sent from another device clears the draft of that group here.
     */
    void message(String server, @Nullable String ownId, modelMessageGroup message);
}
