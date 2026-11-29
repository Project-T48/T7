package com.projectt48.T7.chat;

import com.projectt48.T6.model.modelGroup;
import com.projectt48.T6.model.modelMessageGroup;
import com.projectt48.T7.internal.chat.GroupTable;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Map;

/**
 * The connected groups of a Temple (those the stream is registered to) and, through them, the messages of each.
 *
 * <p>Read and changed from the stream, the services and the display: thread-safe, in the order the groups came. A walk
 * goes over a copy ({@link #snapshot()}). The message list of a group is walked elsewhere under its own lock (the
 * services): adding to it takes the same lock.
 *
 * <p>T8 {@code session.GroupRegistry} before phase 2 of HiF T8-VERS-T7.md.
 */
public interface GroupRegistry {

    /** An empty registry, one per Temple. */
    static GroupRegistry create() {
        return new GroupTable();
    }

    /** A copy of the connected groups, in the order they came, made under the registry's lock. */
    ArrayList<modelGroup> snapshot();

    /** A copy of the table, ids and groups, in the order they came, made under the registry's lock. */
    Map<String, modelGroup> snapshotMap();

    /** Is the group connected? */
    boolean isConnected(@Nullable String idGroup);

    /** The connected group of this id, or {@code null}. */
    @Nullable modelGroup get(@Nullable String idGroup);

    /** Adds the group, or replaces the one of the same id. */
    void put(modelGroup group);

    void remove(@Nullable String idGroup);

    /** Replaces the content of the table by {@code replacement}, the registry staying the same. */
    void replaceAll(@Nullable Map<String, modelGroup> replacement);

    /**
     * The messages of the connected group, or {@code null} when it is not connected or has no list. The list is the
     * real one: the stream, the services and the display change it together.
     */
    @Nullable ArrayList<modelMessageGroup> messages(@Nullable String idGroup);

    /** Adds a message to the group's list, at the top or at the end; nothing when the group has no list. */
    void addMessage(@Nullable String idGroup, boolean first, modelMessageGroup message);

    /** Adds messages to the group's list, at the top or at the end; nothing when the group has no list. */
    void addMessages(@Nullable String idGroup, boolean first, ArrayList<modelMessageGroup> added);

    /** Forgets every group, with its messages: the session changes account. */
    void clear();
}
