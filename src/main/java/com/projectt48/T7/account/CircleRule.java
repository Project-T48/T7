package com.projectt48.T7.account;

import com.projectt48.T6.model.modelCircle;
import com.projectt48.T6.model.modelCircleRights;
import com.projectt48.T6.model.modelUserWs;
import com.projectt48.T7.internal.account.CircleTable;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * The circle rights of an account, <b>as HiF computed them</b> (owner, 2026-11-09: HiF is the only source of truth;
 * HiF T8-VERS-T7.md, phase 5). The client no longer deduces them from the circles and the purchases:
 *
 * <ul>
 *   <li>for the account logged in: its full rights ({@code modelCircleRights}), read again by {@link AccountState};</li>
 *   <li>for another account: what its public profile carries, the circle held and how long its messages show.</li>
 * </ul>
 *
 * <p>While HiF said nothing, the rule is not resolved ({@link #isResolved()}) and gives zeros: no right is invented by
 * the client. The server applies its own anyway.
 *
 * <p>T8 {@code fonctionCompilCircleRule} (without its Android resources) before phase 5.
 */
public interface CircleRule {

    /**
     * @param profile the account's public profile, {@code null} while the server did not give it
     * @param circles the catalogue of the circles, {@code null} while it is not received
     * @param rights  the rights HiF computed, for the account logged in only; {@code null} otherwise
     */
    static CircleRule of(@Nullable modelUserWs profile, @Nullable List<modelCircle> circles,
                         @Nullable modelCircleRights rights) {
        return new CircleTable(profile, circles, rights);
    }

    /** The cap of a video or a sound, in minutes, for a display time in milliseconds: hours of display → minutes. */
    static long mediaDurationLimitMinutes(long displayMs) {
        return CircleTable.mediaDurationLimitMinutes(displayMs);
    }

    /** A video's length in minutes, rounded up: 5 min 30 s counts as 6 and is over a cap of 5. */
    static long videoDurationMinutes(long durationMs) {
        return CircleTable.videoDurationMinutes(durationMs);
    }

    /** An image's size in MB, rounded up like a video's length: 5.9 MB counts as 6 and is over a cap of 5. */
    static long imageSizeMegabytes(long bytes) {
        return CircleTable.imageSizeMegabytes(bytes);
    }

    /**
     * True when HiF said the circle held and the catalogue knows it. Otherwise the values are zeros, and a caller that
     * keeps the result must not freeze it.
     */
    boolean isResolved();

    /** The circle of the catalogue with this id, {@code null} when unknown. */
    @Nullable modelCircle circle(@Nullable String idCircle);

    /** The circle held, as HiF computed it; {@code null} while it did not say or the catalogue is missing. */
    @Nullable modelCircle actualCircle();

    /** The law level of the circle held, 0 when unknown. */
    int lawLevel();

    /** How long the messages show, in milliseconds; 0 while HiF did not say. */
    long timeDisplay();

    /** The largest media, in MB (account logged in). */
    int sizeMegabytes();

    /** The cap of an image in bytes, to compare with a file's real length: the circle's rule is in MB. */
    long sizeBytes();

    /**
     * The cap of a video's or a sound's length, in minutes: the number of <em>hours</em> the circle's messages show
     * (purchases included), read as minutes — 2 h of display give 2 min of media (owner, 2026-11-13).
     */
    long mediaDurationMinutes();

    /** How many media a message may carry (account logged in). */
    int mediaCount();

    /** How many accounts a private conversation may hold (account logged in). */
    int conversationMembers();

    /**
     * Whether the circle held lets this kind of media be sent.
     *
     * @param whenUnknown the answer while HiF did not give the rights
     */
    boolean grants(MediaKind kind, boolean whenUnknown);
}
