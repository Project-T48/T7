package com.projectt48.T7.internal.chat;

import com.projectt48.T6.model.modelKeyGroupUser;
import com.projectt48.T7.chat.GroupKeys;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The merge behind {@link GroupKeys#merged}. */
public final class GroupKeyMerge {

    private GroupKeyMerge() {
    }

    public static GroupKeys.Merge merged(@Nullable List<modelKeyGroupUser> kept,
                                         @Nullable List<modelKeyGroupUser> received) {
        final Map<String, modelKeyGroupUser> byGroup = new LinkedHashMap<>();
        if (kept != null) {
            for (modelKeyGroupUser key : kept) {
                if (key != null && key.getIdGroup() != null) byGroup.put(key.getIdGroup(), key);
            }
        }
        final Map<String, modelKeyGroupUser> answer = new LinkedHashMap<>();
        if (received != null) {
            for (modelKeyGroupUser key : received) {
                if (key != null && key.getIdGroup() != null) answer.put(key.getIdGroup(), key);
            }
        }
        int replaced = 0;
        for (Map.Entry<String, modelKeyGroupUser> entry : answer.entrySet()) {
            if (byGroup.put(entry.getKey(), entry.getValue()) != null) replaced++;
        }
        return new GroupKeys.Merge(new ArrayList<>(byGroup.values()), answer.size(), replaced,
                answer.size() - replaced);
    }
}
