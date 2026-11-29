package com.projectt48.T7.internal.chat;

import com.projectt48.T6.model.modelGroup;
import com.projectt48.T6.model.modelRequestGroup;
import com.projectt48.T7.chat.GroupRows;
import com.projectt48.T7.chat.TempleKey;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The {@link GroupRows} of one tab. */
public final class GroupRowTable implements GroupRows {

    /** A row: equal to another when it shows the same object (not an equal one) at the same revision. */
    static final class Entry implements Row {
        private final Object item;
        private final int revision;
        private final String server;

        Entry(Object item, int revision) {
            this(item, revision, "");
        }

        Entry(Object item, int revision, String server) {
            this.item = item;
            this.revision = revision;
            this.server = server;
        }

        Entry revised(Object newItem) {
            return new Entry(newItem, revision + 1, server);
        }

        @Override
        public Object item() {
            return item;
        }

        @Override
        public int revision() {
            return revision;
        }

        @Override
        public String server() {
            return server;
        }

        @Override
        public boolean equals(@Nullable Object other) {
            return other instanceof Entry that && item == that.item && revision == that.revision;
        }

        @Override
        public int hashCode() {
            return 31 * System.identityHashCode(item) + revision;
        }
    }

    private final ArrayList<Entry> groups = new ArrayList<>();
    private final ArrayList<Entry> requests = new ArrayList<>();
    private final Map<String, Integer> groupPositions = new HashMap<>();
    private final Map<String, Integer> requestPositions = new HashMap<>();

    // ---- groups ----

    @Override
    public int groupCount() {
        return groups.size();
    }

    @Override
    public @Nullable modelGroup groupAt(int position) {
        return position >= 0 && position < groups.size() ? (modelGroup) groups.get(position).item : null;
    }

    @Override
    public List<Row> groupRows() {
        return Collections.unmodifiableList(new ArrayList<Row>(groups));
    }

    @Override
    public int indexOfGroup(@Nullable String idGroup) {
        return indexOfGroup("", idGroup);
    }

    @Override
    public int indexOfGroup(String server, @Nullable String idGroup) {
        if (idGroup == null) return -1;
        final Integer position = groupPositions.get(keyOf(server, idGroup));
        return position != null ? position : -1;
    }

    /** A group's key in the list: its id for the Sanctuary, its Temple and its id for a favourite. */
    private static String keyOf(String server, String idGroup) {
        return TempleKey.of(server, idGroup);
    }

    @Override
    public @Nullable Range insertGroups(List<modelGroup> toAdd, boolean atStart) {
        return insertGroups("", toAdd, atStart);
    }

    @Override
    public @Nullable Range insertGroups(String server, List<modelGroup> toAdd, boolean atStart) {
        final Set<String> present = new HashSet<>(groupPositions.keySet());
        final ArrayList<Entry> fresh = new ArrayList<>();
        for (modelGroup group : toAdd) {
            if (group != null && group.getIdGroup() != null && present.add(keyOf(server, group.getIdGroup()))) {
                fresh.add(new Entry(group, 0, server));
            }
        }
        if (fresh.isEmpty()) return null;
        final int start = atStart ? 0 : groups.size();
        groups.addAll(start, fresh);
        reindexGroups();
        return new Range(start, fresh.size());
    }

    @Override
    public int replaceGroup(modelGroup group) {
        final int index = indexOfGroup(group.getIdGroup());
        if (index >= 0) groups.set(index, groups.get(index).revised(group));
        return index;
    }

    @Override
    public int touchGroup(@Nullable String idGroup) {
        final int index = indexOfGroup(idGroup);
        if (index >= 0) groups.set(index, groups.get(index).revised(groups.get(index).item));
        return index;
    }

    @Override
    public void touchAll() {
        for (int i = 0; i < groups.size(); i++) groups.set(i, groups.get(i).revised(groups.get(i).item));
        for (int i = 0; i < requests.size(); i++) requests.set(i, requests.get(i).revised(requests.get(i).item));
    }

    @Override
    public int removeGroup(@Nullable String idGroup) {
        return removeGroup("", idGroup);
    }

    @Override
    public int removeGroup(String server, @Nullable String idGroup) {
        final int index = indexOfGroup(server, idGroup);
        if (index < 0) return -1;
        groups.remove(index);
        reindexGroups();
        return index;
    }

    @Override
    public int reportedCount() {
        int reported = 0;
        for (Entry row : groups) {
            if (((modelGroup) row.item).isReported()) reported++;
        }
        return reported;
    }

    private void reindexGroups() {
        groupPositions.clear();
        for (int i = 0; i < groups.size(); i++) {
            final Entry row = groups.get(i);
            groupPositions.put(keyOf(row.server, ((modelGroup) row.item).getIdGroup()), i);
        }
    }

    // ---- requests ----

    @Override
    public int requestCount() {
        return requests.size();
    }

    @Override
    public @Nullable modelRequestGroup requestAt(int position) {
        return position >= 0 && position < requests.size() ? (modelRequestGroup) requests.get(position).item : null;
    }

    @Override
    public List<Row> requestRows() {
        return Collections.unmodifiableList(new ArrayList<Row>(requests));
    }

    @Override
    public int indexOfRequest(modelRequestGroup request) {
        return indexOfRequest("", request);
    }

    @Override
    public int indexOfRequest(String server, modelRequestGroup request) {
        final Integer position = requestPositions.get(keyOf(server, request));
        return position != null ? position : -1;
    }

    @Override
    public @Nullable Range insertRequests(List<modelRequestGroup> toAdd, boolean atStart) {
        return insertRequests("", toAdd, atStart);
    }

    @Override
    public @Nullable Range insertRequests(String server, List<modelRequestGroup> toAdd, boolean atStart) {
        final Set<String> present = new HashSet<>(requestPositions.keySet());
        final ArrayList<Entry> fresh = new ArrayList<>();
        for (modelRequestGroup request : toAdd) {
            if (request != null && present.add(keyOf(server, request))) fresh.add(new Entry(request, 0, server));
        }
        if (fresh.isEmpty()) return null;
        final int start = atStart ? 0 : requests.size();
        requests.addAll(start, fresh);
        reindexRequests();
        return new Range(start, fresh.size());
    }

    @Override
    public int replaceRequest(modelRequestGroup request) {
        return replaceRequest("", request);
    }

    @Override
    public int replaceRequest(String server, modelRequestGroup request) {
        final int index = indexOfRequest(server, request);
        if (index >= 0) requests.set(index, requests.get(index).revised(request));
        return index;
    }

    @Override
    public int removeRequestsOfGroup(@Nullable String idGroup) {
        return removeRequestsOfGroup("", idGroup);
    }

    @Override
    public int removeRequestsOfGroup(String server, @Nullable String idGroup) {
        if (idGroup == null) return 0;
        final int before = requests.size();
        requests.removeIf(row -> row.server.equals(server)
                && idGroup.equals(((modelRequestGroup) row.item).getIdGroup()));
        final int removed = before - requests.size();
        if (removed > 0) reindexRequests();
        return removed;
    }

    private void reindexRequests() {
        requestPositions.clear();
        for (int i = 0; i < requests.size(); i++) {
            requestPositions.put(keyOf(requests.get(i).server, (modelRequestGroup) requests.get(i).item), i);
        }
    }

    public static boolean sameRequest(modelRequestGroup a, modelRequestGroup b) {
        return a == b || keyOf("", a).equals(keyOf("", b));
    }

    /** The (group, requester) pair of a request; a missing id counts as an empty one, as for a new model. */
    private static String keyOf(String server, modelRequestGroup request) {
        final String idGroup = request.getIdGroup() != null ? request.getIdGroup() : "";
        final String idUser = request.getIdUserRequest() != null ? request.getIdUserRequest() : "";
        return TempleKey.of(server, idGroup + '\n' + idUser);
    }
}
