package com.projectt48.T7.records;

import com.projectt48.T6.enums.enumGroupContent;

import java.util.Set;

/**
 * What a HiF offers, read on its card (route {@code selectHiF}): the contents it switched off for everyone (HiF beta-32)
 * and the state of its ephemeral groups (HiF beta-106, owner 2026-12-07).
 *
 * @param disabled  the kinds switched off; {@code location} is the map and everything placed on it
 * @param meshState {@link #MESH_ON}, or why a new ephemeral group or member is refused now: {@code disabled}
 *                  (switched off by the administration: the host hides them), {@code port} (the relay port is not open
 *                  or not available), {@code relay} (the phones cannot reach the relay). A HiF older than beta-106
 *                  says nothing: {@link #MESH_ON}, HiF refuses anyway
 */
public record instanceContents(Set<enumGroupContent> disabled, String meshState, String conversationState,
                               int voiceNoteSeconds, int shortLoopSeconds, int slideSeconds, contentLimits limits) {

    public static final String MESH_ON = "on";
    /** The longest voice note when the card does not say it (a HiF older than beta-131): five minutes. */
    public static final int VOICE_NOTE_SECONDS = 300;
    /** The longest short loop when the card does not say it (a HiF older than beta-133): six seconds. */
    public static final int SHORT_LOOP_SECONDS = 6;
    /** The longest a slideshow photo stays when the card does not say it (a HiF older than beta-133): eight seconds. */
    public static final int SLIDE_SECONDS = 8;

    /**
     * @param conversationState {@code on}, or {@code disabled} when the administration switched the conversations
     *                          between two accounts off (HiF beta-110, CONVERSATIONS.md); a HiF older than beta-110
     *                          says nothing: {@code disabled}, it does not know them
     * @param voiceNoteSeconds  the longest voice note this HiF sets for its accounts (HiF FORMATS.md step 3, owner
     *                          2026-12-14: « fixée par le HiF master »); 0 or less (not said): {@link #VOICE_NOTE_SECONDS}
     * @param shortLoopSeconds  the longest short loop this HiF sets (HiF beta-133, 3 to 6 s); 0 or less:
     *                          {@link #SHORT_LOOP_SECONDS}
     * @param slideSeconds      the longest a slideshow photo stays (HiF beta-133, 4 to 8 s); 0 or less: {@link #SLIDE_SECONDS}
     * @param limits            the limits of the events and surveys (HiF beta-136); {@code null}: those before
     */
    public instanceContents {
        disabled = disabled == null ? Set.of() : Set.copyOf(disabled);
        if (meshState == null || meshState.isBlank()) meshState = MESH_ON;
        if (conversationState == null || conversationState.isBlank()) conversationState = "disabled";
        if (voiceNoteSeconds <= 0) voiceNoteSeconds = VOICE_NOTE_SECONDS;
        if (shortLoopSeconds <= 0) shortLoopSeconds = SHORT_LOOP_SECONDS;
        if (slideSeconds <= 0) slideSeconds = SLIDE_SECONDS;
        if (limits == null) limits = contentLimits.defaults();
    }

    /** The card as it was before the limits of the events and surveys (HiF before beta-136). */
    public instanceContents(Set<enumGroupContent> disabled, String meshState, String conversationState,
                            int voiceNoteSeconds, int shortLoopSeconds, int slideSeconds) {
        this(disabled, meshState, conversationState, voiceNoteSeconds, shortLoopSeconds, slideSeconds, null);
    }

    /** The card as it was before the loop and slide durations (HiF before beta-133). */
    public instanceContents(Set<enumGroupContent> disabled, String meshState, String conversationState,
                            int voiceNoteSeconds) {
        this(disabled, meshState, conversationState, voiceNoteSeconds, 0, 0);
    }

    /** The card as it was before the voice notes (HiF before beta-131). */
    public instanceContents(Set<enumGroupContent> disabled, String meshState, String conversationState) {
        this(disabled, meshState, conversationState, 0, 0, 0);
    }

    /** The card as it was before the conversations (HiF before beta-110). */
    public instanceContents(Set<enumGroupContent> disabled, String meshState) {
        this(disabled, meshState, null, 0, 0, 0);
    }

    /** Does the HiF offer the conversations between two accounts (HiF CONVERSATIONS.md)? */
    public boolean conversationsOffered() {
        return "on".equals(conversationState);
    }

    /** Does the HiF offer the ephemeral groups at all (not switched off by its administration)? */
    public boolean meshOffered() {
        return !"disabled".equals(meshState);
    }
}
