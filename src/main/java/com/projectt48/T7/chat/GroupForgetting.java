package com.projectt48.T7.chat;

import com.projectt48.T6.model.modelGroup;
import com.projectt48.T6.model.modelKeyGroupUser;
import com.projectt48.T6.model.modelRequestGroup;
import com.projectt48.T7.internal.chat.GroupRemoval;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * What the client keeps of a group its creator deleted: the same rule for each list kept on the device (the lists of
 * groups, the join requests, the keys).
 *
 * <p>Each one returns the list without the group, or {@code null} when it did not hold it (nothing to write). The list
 * given is not changed.
 *
 * <p>T8 {@code session.GroupForgetting} before phase 2 of HiF T8-VERS-T7.md.
 */
public interface GroupForgetting {

    /** The groups of a list, less this one. */
    static @Nullable ArrayList<modelGroup> withoutGroup(@Nullable List<modelGroup> groups, @Nullable String idGroup) {
        return GroupRemoval.withoutGroup(groups, idGroup);
    }

    /** The join requests, less those to this group, from any account. */
    static @Nullable ArrayList<modelRequestGroup> withoutRequests(@Nullable List<modelRequestGroup> requests,
                                                                   @Nullable String idGroup) {
        return GroupRemoval.withoutRequests(requests, idGroup);
    }

    /** The keys of the groups, less the one of this group. */
    static @Nullable ArrayList<modelKeyGroupUser> withoutKey(@Nullable List<modelKeyGroupUser> keys,
                                                              @Nullable String idGroup) {
        return GroupRemoval.withoutKey(keys, idGroup);
    }
}
