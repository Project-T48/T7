package com.projectt48.T7.internal.chat;

import com.projectt48.T6.enums.enumRefMedia;
import com.projectt48.T6.model.format.enumMessageFormat;
import com.projectt48.T6.model.format.modelMessageFormat;
import com.projectt48.T6.model.format.modelTextCard;
import com.projectt48.T6.model.format.modelVeil;
import com.projectt48.T6.model.format.modelVoiceWave;
import com.projectt48.T7.account.CircleRule;
import com.projectt48.T7.account.MediaKind;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * The rules of the forms of a message (HiF FORMATS.md), the same HiF applies ({@code MessageFormats}): which forms the
 * author's circle opens, and whether a message holds before it is sent. Not for the Vigil.
 */
public final class FormatRules {

    private static final Set<String> WARNINGS = Set.of(modelVeil.SPOILER, modelVeil.SENSITIVE, modelVeil.OTHER);

    private FormatRules() {
    }

    /** The forms the author's circle opens, in the enum's order; the classic one and the text card always. */
    public static List<enumMessageFormat> open(CircleRule circle) {
        final List<enumMessageFormat> open = new ArrayList<>();
        for (enumMessageFormat format : enumMessageFormat.values()) {
            boolean granted = true;
            for (String reward : format.rewards()) {
                final MediaKind kind = kind(reward);
                if (kind == null || !circle.grants(kind, false)) granted = false;
            }
            if (granted) open.add(format);
        }
        return open;
    }

    private static @Nullable MediaKind kind(String reward) {
        for (MediaKind kind : MediaKind.values()) if (kind.right().equals(reward)) return kind;
        return null;
    }

    /**
     * Why this message cannot be sent in this form; {@code null} when it holds. The reasons are HiF's: {@code media},
     * {@code card}, {@code wave}, {@code veil}.
     *
     * @param media the kinds of the media, in the order they are sent
     */
    public static @Nullable String problem(modelMessageFormat format, List<enumRefMedia> media) {
        final enumMessageFormat kind = format.format();
        if (kind == null) return "unreadable";
        if (!kind.carries(media)) return "media";
        final modelTextCard card = format.card();
        if (kind == enumMessageFormat.textCard) {
            if (card == null || card.text() == null || card.text().isBlank()
                    || card.text().length() > modelTextCard.MAX_TEXT) return "card";
        } else if (card != null) {
            return "card";
        }
        final modelVoiceWave wave = format.wave();
        if (kind == enumMessageFormat.voiceNote) {
            if (wave == null || wave.durationMs() <= 0 || wave.peaks() == null
                    || wave.peaks().size() != modelVoiceWave.PEAKS
                    || wave.peaks().stream().anyMatch(peak -> peak == null || peak < 0 || peak > 100)) return "wave";
        } else if (wave != null) {
            return "wave";
        }
        final modelVeil veil = format.veil();
        if (veil != null) {
            final String label = veil.label() == null ? "" : veil.label();
            if (!WARNINGS.contains(veil.warning()) || label.length() > modelVeil.MAX_LABEL
                    || (modelVeil.OTHER.equals(veil.warning()) && label.isBlank())) return "veil";
        }
        if ((veil != null || format.viewOnce()) && media.isEmpty()) return "media";
        return null;
    }

    /** The form a reader's T8 shows: a later version it does not know, or none, is the classic one. */
    public static enumMessageFormat shown(@Nullable modelMessageFormat format) {
        if (format == null || format.format() == null || format.version() > modelMessageFormat.VERSION) {
            return enumMessageFormat.classic;
        }
        return format.format();
    }

    /**
     * Was this message, sent in single view, already opened by this reader? HiF then gives it without its media
     * (HiF {@code ViewOnceStore}); its author always keeps them.
     */
    public static boolean spent(com.projectt48.T6.model.modelMessageGroup message, @Nullable String reader) {
        final modelMessageFormat format = message.getFormat();
        if (format == null || !format.viewOnce()) return false;
        if (reader != null && reader.equals(message.getIdUser())) return false;
        return message.getMediaSends() == null || message.getMediaSends().isEmpty();
    }
}
