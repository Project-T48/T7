package com.projectt48.T7.chat;

import com.projectt48.T6.model.modelMessageGroup;
import com.projectt48.T7.internal.chat.MessageMerging;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;

/**
 * What loading the older messages keeps of the server's answer. The server gives every message of the group, not a
 * page: the shown list takes only those it lacks, or each reload doubled it.
 *
 * <p>T8 {@code MessageMerge} before phase 2 of HiF T8-VERS-T7.md.
 */
public interface MessageMerge {

    /**
     * The ids of the messages of the list, read under its lock (the stream's threads write it under the same lock).
     * The waiting rows ({@code null}) and the messages without id have none.
     */
    static Set<String> idsOf(List<modelMessageGroup> messages) {
        return MessageMerging.idsOf(messages);
    }

    /** The received messages {@code known} lacks, in the order of the answer, each once (a repeat keeps its first place). */
    static ArrayList<modelMessageGroup> missing(Collection<String> known, List<modelMessageGroup> received) {
        return MessageMerging.missing(known, received);
    }

    /** The authors of these messages, each once, in the order they appear: the profiles the screen asks for. */
    static ArrayList<String> authorsOf(@Nullable List<modelMessageGroup> messages) {
        return MessageMerging.authorsOf(messages);
    }
}
