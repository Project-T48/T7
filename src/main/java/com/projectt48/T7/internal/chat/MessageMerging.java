package com.projectt48.T7.internal.chat;

import com.projectt48.T6.model.modelMessageGroup;
import com.projectt48.T7.chat.MessageMerge;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** The merging behind {@link MessageMerge}. */
public final class MessageMerging {

    private MessageMerging() {
    }

    public static Set<String> idsOf(List<modelMessageGroup> messages) {
        final Set<String> ids = new HashSet<>();
        synchronized (messages) {
            for (modelMessageGroup message : messages) {
                if (message != null && message.getIdMessage() != null) ids.add(message.getIdMessage());
            }
        }
        return ids;
    }

    public static ArrayList<modelMessageGroup> missing(Collection<String> known, List<modelMessageGroup> received) {
        final Set<String> seen = new HashSet<>(known);
        final ArrayList<modelMessageGroup> missing = new ArrayList<>();
        for (modelMessageGroup message : received) {
            if (message != null && message.getIdMessage() != null && seen.add(message.getIdMessage())) {
                missing.add(message);
            }
        }
        return missing;
    }

    public static ArrayList<String> authorsOf(@Nullable List<modelMessageGroup> messages) {
        final ArrayList<String> authors = new ArrayList<>();
        if (messages == null) return authors;
        for (modelMessageGroup message : messages) {
            if (message != null && message.getIdUser() != null && !authors.contains(message.getIdUser())) {
                authors.add(message.getIdUser());
            }
        }
        return authors;
    }
}
