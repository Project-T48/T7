package com.projectt48.T7.internal.chat;

import com.projectt48.T6.enums.enumTypeGroup;
import com.projectt48.T6.model.modelGroup;
import com.projectt48.T7.chat.GroupRowRules;
import org.jspecify.annotations.Nullable;

/** The checks behind {@link GroupRowRules}. */
public final class GroupRowChecks {

    private GroupRowChecks() {
    }

    public static boolean creatorOfPrivate(@Nullable modelGroup group, @Nullable String me) {
        // a conversation between two accounts has no owner (HiF CONVERSATIONS.md): who opened it leaves it like the other
        return group != null && me != null && !me.isEmpty() && group.getTypeGroup() == enumTypeGroup.Private
                && !group.isConversation() && me.equals(group.getIdUser());
    }
}
