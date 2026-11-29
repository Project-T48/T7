package com.projectt48.T7.internal.chat;

import com.projectt48.T6.model.modelGroup;
import com.projectt48.T6.model.modelMessageGroup;
import com.projectt48.T7.chat.GroupRegistry;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The {@link GroupRegistry}: a synchronized table (it keeps the null keys callers always gave it) in the order the
 * groups came; always the same instance, which never leaves the registry.
 */
public final class GroupTable implements GroupRegistry {

    private final Map<String, modelGroup> groups = Collections.synchronizedMap(new LinkedHashMap<>());

    @Override
    public ArrayList<modelGroup> snapshot() {
        synchronized (groups) {
            return new ArrayList<>(groups.values());
        }
    }

    @Override
    public Map<String, modelGroup> snapshotMap() {
        synchronized (groups) {
            return new LinkedHashMap<>(groups);
        }
    }

    @Override
    public boolean isConnected(@Nullable String idGroup) {
        return groups.containsKey(idGroup);
    }

    @Override
    public @Nullable modelGroup get(@Nullable String idGroup) {
        return groups.get(idGroup);
    }

    @Override
    public void put(modelGroup group) {
        groups.put(group.getIdGroup(), group);
    }

    @Override
    public void remove(@Nullable String idGroup) {
        groups.remove(idGroup);
    }

    @Override
    public void replaceAll(@Nullable Map<String, modelGroup> replacement) {
        if (replacement == groups) return;
        // copied before clearing: a replacement drawn from the table would otherwise be empty
        final Map<String, modelGroup> copy = replacement != null ? new LinkedHashMap<>(replacement)
                : new LinkedHashMap<>();
        synchronized (groups) {
            groups.clear();
            groups.putAll(copy);
        }
    }

    @Override
    public @Nullable ArrayList<modelMessageGroup> messages(@Nullable String idGroup) {
        final modelGroup group = groups.get(idGroup);
        if (group != null && group.getInfoMessage() != null && group.getInfoMessage().getMessageGroups() != null) {
            return group.getInfoMessage().getMessageGroups();
        }
        return null;
    }

    @Override
    public void addMessage(@Nullable String idGroup, boolean first, modelMessageGroup message) {
        final ArrayList<modelMessageGroup> messages = messages(idGroup);
        if (messages == null) return;
        // the list is walked elsewhere under its own lock (the services)
        synchronized (messages) {
            if (first) messages.add(0, message);
            else messages.add(message);
        }
    }

    @Override
    public void addMessages(@Nullable String idGroup, boolean first, ArrayList<modelMessageGroup> added) {
        final ArrayList<modelMessageGroup> messages = messages(idGroup);
        if (messages == null) return;
        synchronized (messages) {
            if (first) messages.addAll(0, added);
            else messages.addAll(added);
        }
    }

    @Override
    public void clear() {
        groups.clear();
    }
}
