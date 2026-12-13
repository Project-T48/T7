package com.projectt48.T7.chat;

import com.projectt48.T6.enums.enumRefMedia;
import com.projectt48.T6.model.format.enumMessageFormat;
import com.projectt48.T6.model.format.modelMessageFormat;
import com.projectt48.T7.account.CircleRule;
import com.projectt48.T7.internal.chat.FormatRules;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * The forms of a message of a group or of a conversation (HiF FORMATS.md, owner 2026-12-13): a text card,
 * before/after, a voice note…, hidden behind a warning or opened once. The rules are HiF's; T7 applies them before
 * sending so T8 explains a refusal instead of meeting it. Never in the Vigil.
 */
public interface MessageFormats {

    /** The forms the author's circle opens; the classic one and the text card always. */
    static List<enumMessageFormat> open(CircleRule circle) {
        return FormatRules.open(circle);
    }

    /**
     * Why this message cannot be sent in this form ({@code media}, {@code card}, {@code wave}, {@code veil});
     * {@code null} when it holds.
     *
     * @param media the kinds of its media, in the order they are sent
     */
    static @Nullable String problem(modelMessageFormat format, List<enumRefMedia> media) {
        return FormatRules.problem(format, media);
    }

    /** The form to show: one unknown to this version, or none, is the classic one. */
    static enumMessageFormat shown(@Nullable modelMessageFormat format) {
        return FormatRules.shown(format);
    }

    /** Was this message, sent in single view, already opened by this reader (HiF gives it without its media)? */
    static boolean spent(com.projectt48.T6.model.modelMessageGroup message, @Nullable String reader) {
        return FormatRules.spent(message, reader);
    }
}
