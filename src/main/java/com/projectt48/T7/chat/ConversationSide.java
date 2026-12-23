package com.projectt48.T7.chat;

import com.projectt48.T6.enums.enumConversationWriting;
import com.projectt48.T6.model.modelGroup;
import org.jspecify.annotations.Nullable;

/**
 * Where an account stands in a conversation between two accounts when one of them is in the 13th circle (HiF UNDERGROUND.md
 * §6.4, owner 2026-12-23): the one that is there only reads, until the other one lets it write.
 */
public enum ConversationSide {
    /** Any other group, or neither account is in the 13th circle: nothing to say. */
    ORDINARY,
    /** The viewer is in the 13th circle: it reads, the other one did not let it write. */
    ONLY_READS,
    /** The viewer is in the 13th circle, and the other one lets it write. */
    LET_WRITE,
    /** The other one is in the 13th circle and only reads: the viewer may let it write. */
    MAY_OPEN,
    /** The other one is in the 13th circle and writes: the viewer may stop it. */
    MAY_CLOSE;

    /**
     * Neither account, or both, in the 13th circle: nothing to say, whatever the group still carries, so that the state
     * ends with the stay without waiting for the server. A group that says nothing is locked, the rule by default.
     *
     * @param viewerInside is the viewer in the 13th circle ({@link UndergroundRegistry#inLastTier})?
     * @param otherInside  is the other account there?
     */
    public static ConversationSide of(@Nullable modelGroup group, boolean viewerInside, boolean otherInside) {
        if (group == null || !group.isConversation() || viewerInside == otherInside) return ORDINARY;
        final boolean opened = group.getConversationWriting() == enumConversationWriting.opened;
        return viewerInside ? opened ? LET_WRITE : ONLY_READS : opened ? MAY_CLOSE : MAY_OPEN;
    }

    /** May the viewer write? */
    public boolean writes() {
        return this != ONLY_READS;
    }
}
