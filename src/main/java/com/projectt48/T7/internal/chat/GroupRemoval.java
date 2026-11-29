package com.projectt48.T7.internal.chat;

import com.projectt48.T6.model.modelGroup;
import com.projectt48.T6.model.modelKeyGroupUser;
import com.projectt48.T6.model.modelRequestGroup;
import com.projectt48.T7.chat.GroupForgetting;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/** The rule behind {@link GroupForgetting}. */
public final class GroupRemoval {

    private GroupRemoval() {
    }

    public static @Nullable ArrayList<modelGroup> withoutGroup(@Nullable List<modelGroup> groups,
                                                               @Nullable String idGroup) {
        return without(groups, idGroup, group -> group != null ? group.getIdGroup() : null);
    }

    public static @Nullable ArrayList<modelRequestGroup> withoutRequests(@Nullable List<modelRequestGroup> requests,
                                                                         @Nullable String idGroup) {
        return without(requests, idGroup, request -> request != null ? request.getIdGroup() : null);
    }

    public static @Nullable ArrayList<modelKeyGroupUser> withoutKey(@Nullable List<modelKeyGroupUser> keys,
                                                                    @Nullable String idGroup) {
        return without(keys, idGroup, key -> key != null ? key.getIdGroup() : null);
    }

    private static <T> @Nullable ArrayList<T> without(@Nullable List<T> items, @Nullable String idGroup,
                                                      Function<T, String> groupOf) {
        if (items == null || idGroup == null) return null;
        final ArrayList<T> kept = new ArrayList<>(items.size());
        boolean found = false;
        for (T item : items) {
            if (idGroup.equals(groupOf.apply(item))) found = true;
            else kept.add(item);
        }
        return found ? kept : null;
    }
}
