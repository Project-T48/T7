package com.projectt48.T7.chat;

import com.projectt48.T6.model.modelMessageGroup;
import com.projectt48.T7.internal.chat.MurmurField;
import com.projectt48.T7.internal.chat.MurmurWire;
import org.jspecify.annotations.Nullable;

import java.util.function.Supplier;

/**
 * What one text field announces to the other members of its group: « il écrit », then « il a fini »; one per field.
 *
 * <p>The announcement carries the id of its group, one static id per group (defect D15 of the tests of 2026-11-25,
 * owner's decision in HiF IL-ECRIT.md §6): the members show one line per group ({@link MurmurBoard}). The draft rides
 * along for the account's other devices ({@link MurmurFrames}). This decides the announcement and keeps the id of the
 * message to come; sending it belongs to the caller. Not thread-safe: the field's own thread.
 *
 * <p>T8 {@code TypingPresence} before phase 2 of HiF T8-VERS-T7.md.
 */
public interface Murmur {

    /**
     * While the user keeps typing, the announcement is repeated this often, so that the line of the members, which goes
     * away after {@link MurmurBoard#MAX_AGE_MS} without news, stays as long as the typing.
     */
    long REFRESH_MS = 30_000;

    /** The announcement the field must make. */
    enum Signal {
        /** Nothing to announce. */
        NONE,
        /** Announce that the user is typing. */
        TYPING,
        /** Take the line away. */
        STOPPED
    }

    /** @param ids gives a new message id */
    static Murmur create(Supplier<String> ids) {
        return new MurmurField(ids);
    }

    /**
     * The announcement as the stream relays it: a message without text, with the id of the group, under the key of
     * presence (or of end of presence) of the group.
     *
     * @param draft the text typed, for the account's other devices (HiF never gives it to the members); {@code null}
     *              when the drafts are not shared, {@code ""} to erase the draft everywhere
     */
    static modelMessageGroup announcement(String idGroup, String idUser, long date, String key, @Nullable String draft) {
        return MurmurWire.announcement(idGroup, idUser, date, key, draft);
    }

    /**
     * What the field announces after a change of its text, decided from this field's own announcements (defect D9 of
     * the tests of 2026-11-24).
     *
     * @param textLength the length of the text after the change
     * @param now        the time of the change
     * @return {@link Signal#TYPING} for a text that is not empty when nothing was announced, or when the last
     * announcement is {@link #REFRESH_MS} old; {@link Signal#STOPPED} for an empty text after an announcement. Erasing
     * a character of a text that keeps others does not take the line away.
     */
    Signal next(int textLength, long now);

    /** True when the typing of the message to come was announced and not ended. */
    boolean announced();

    /** The id of the message being written, created when first needed. */
    String idMessage();

    /** The message left, or the field was cleared: the next one has another id. */
    void reset();
}
