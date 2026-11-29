package com.projectt48.T7.internal.temple;

import com.projectt48.T6.model.modelGroup;
import com.projectt48.T6.model.modelKeyGroupUser;
import com.projectt48.T6.model.modelKeyPrivateUser;
import com.projectt48.T6.model.modelRegisteredGroupsWs;
import com.projectt48.T7.temple.TempleRules;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * What one Shrine's stream holds, in memory only: its keys, the groups HiF connected there and their keys, the names
 * of the groups followed there. T8's {@code InstanceStreams.Live} before phase 4.
 */
final class ShrineState {

    final String server;
    volatile boolean open;
    volatile @Nullable modelKeyPrivateUser keys;
    /** The keys of the groups connected there, by group. */
    final Map<String, modelKeyGroupUser> groupKeys = new ConcurrentHashMap<>();
    final Set<String> connected = ConcurrentHashMap.newKeySet();
    /** The names of the groups followed there, by group; kept across the openings. */
    final Map<String, String> groupNames = new ConcurrentHashMap<>();
    /**
     * The groups HiF connected for the account, in their order, as the stream gave them; {@code null} until the first
     * registration of this opening (the bubble's pane of that server shows them, HiF DISCUSSION.md phase 3).
     */
    volatile @Nullable Map<String, modelGroup> groups;

    ShrineState(String server) {
        this.server = server;
    }

    /** The stream opened again or ended: its keys and its groups are forgotten, they come again with it. */
    void reset() {
        keys = null;
        groupKeys.clear();
        connected.clear();
        groups = null;
    }

    /** A group the account no longer follows there. */
    void left(String idGroup) {
        connected.remove(idGroup);
        groupKeys.remove(idGroup);
        final @Nullable Map<String, modelGroup> known = groups;
        if (known != null) known.remove(idGroup);
    }

    /** The groups HiF connected, and their keys: only those the account follows there (G7). */
    void connected(@Nullable String idUser, @Nullable modelRegisteredGroupsWs registered) {
        if (registered == null) return;
        @Nullable Map<String, modelGroup> known = groups;
        if (known == null) {
            known = Collections.synchronizedMap(new LinkedHashMap<>());
            groups = known;
        }
        if (registered.getRegisteredGroups() != null && idUser != null) {
            for (modelGroup group : registered.getRegisteredGroups()) {
                // the id of another instance is never taken for the account: only its status for this account counts
                if (!TempleRules.followed(group, idUser)) continue;
                connected.add(group.getIdGroup());
                known.putIfAbsent(group.getIdGroup(), group);
            }
        }
        if (registered.getModelKeyUserGroup() != null) {
            for (modelKeyGroupUser key : registered.getModelKeyUserGroup()) {
                if (key != null && key.getIdGroup() != null) groupKeys.put(key.getIdGroup(), key);
            }
        }
    }

    /** The keys of a group connected there, when the stream's keys came. */
    @Nullable
    modelKeyGroupUser groupKey(String idGroup) {
        if (keys == null || !connected.contains(idGroup)) return null;
        return groupKeys.get(idGroup);
    }

    /** The groups connected there, in their order; {@code null} before the first registration. */
    @Nullable
    List<modelGroup> groups() {
        final @Nullable Map<String, modelGroup> known = groups;
        if (known == null) return null;
        synchronized (known) {
            return new ArrayList<>(known.values());
        }
    }

    /**
     * The followed groups not connected yet, their names kept on the way; empty without the stream's keys.
     */
    List<modelGroup> toConnect(@Nullable List<modelGroup> followed) {
        final List<modelGroup> toRegister = new ArrayList<>();
        final @Nullable modelKeyPrivateUser current = keys;
        if (current == null || current.getKeyGroup() == null || followed == null) return toRegister;
        for (modelGroup group : followed) {
            if (group == null || group.getIdGroup() == null) continue;
            if (group.getName() != null) groupNames.put(group.getIdGroup(), group.getName());
            if (!connected.contains(group.getIdGroup())) toRegister.add(group);
        }
        return toRegister;
    }
}
