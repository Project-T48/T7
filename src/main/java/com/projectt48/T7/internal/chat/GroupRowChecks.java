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
        return group != null && me != null && !me.isEmpty() && group.getTypeGroup() == enumTypeGroup.Private
                && me.equals(group.getIdUser());
    }
}
