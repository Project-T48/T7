package com.projectt48.T7.chat;

import com.projectt48.T6.model.modelGroup;
import com.projectt48.T6.model.modelRequestGroup;
import com.projectt48.T7.internal.chat.GroupRowTable;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * What the list of a tab holds: groups, or the join requests to a private group.
 *
 * <p>It keeps both lists, leaves out the doubles and knows where each item is. It tells no one: the host's adapter
 * publishes a snapshot ({@link #groupRows}, {@link #requestRows}) after each change, and the screen learns the
 * difference. Not thread-safe: the list the screen reads only changes on the display thread.
 *
 * <h2>The positions</h2>
 * Groups are known by their id (and their Temple), requests by their group and the account that made them. The table
 * id → position is computed again after each change (AD-10).
 *
 * <h2>The revisions</h2>
 * The stream sometimes marks a group reported on the very object of the list: comparing two snapshots, which does not
 * look at the fields, would see nothing. Each row carries a revision that {@link #touchGroup}, {@link #replaceGroup} and
 * {@link #replaceRequest} raise: the row whose revision changed is redrawn.
 *
 * <p>The Temple of a row is {@code ""} for the Sanctuary, a favourite's canonical address otherwise (its groups share
 * the tabs, owner, 2026-11-17; two Temples may give one id to two groups).
 *
 * <p>T8 {@code adapter.GroupListModel} before phase 2 of HiF T8-VERS-T7.md.
 */
public interface GroupRows {

    /**
     * A row as the screen compares it: a group or a request, and its revision. Two rows are equal when they show the
     * same object at the same revision. A row never changes: a change gives a new row.
     */
    interface Row {

        /** A {@code modelGroup} or a {@code modelRequestGroup}. */
        Object item();

        int revision();

        /** The Temple of the item: {@code ""} for the Sanctuary, a favourite's canonical address otherwise. */
        String server();
    }

    /** A range of rows inserted. */
    record Range(int start, int count) {
    }

    static GroupRows create() {
        return new GroupRowTable();
    }

    /** True when both requests aim at the same group and come from the same account. */
    static boolean sameRequest(modelRequestGroup a, modelRequestGroup b) {
        return GroupRowTable.sameRequest(a, b);
    }

    // ---- groups ----

    int groupCount();

    /** The group at this position, or {@code null} out of the list. */
    @Nullable modelGroup groupAt(int position);

    /** A snapshot of the list, which can be kept: the list itself changes. */
    List<Row> groupRows();

    /** The position of the Sanctuary's group, or -1. */
    int indexOfGroup(@Nullable String idGroup);

    /** The position of the group of that Temple ({@code ""}: the Sanctuary), or -1. */
    int indexOfGroup(String server, @Nullable String idGroup);

    /**
     * Inserts at once the Sanctuary's groups the list lacks (by id: the stream sends groups again, and a batch may
     * repeat itself). A missing group or one without id does not come in.
     *
     * @param atStart insert before the groups present rather than after
     * @return the range inserted, or {@code null} when nothing is new
     */
    @Nullable Range insertGroups(List<modelGroup> toAdd, boolean atStart);

    /** The same for the groups of one Temple ({@code ""}: the Sanctuary). */
    @Nullable Range insertGroups(String server, List<modelGroup> toAdd, boolean atStart);

    /**
     * Replaces the Sanctuary's group of the same id and raises its row's revision: it is redrawn even if the object is
     * the same.
     *
     * @return its position, or -1 when the list does not hold it
     */
    int replaceGroup(modelGroup group);

    /** Raises the revision of the group's row: it changed in place, it is redrawn; its position, or -1. */
    int touchGroup(@Nullable String idGroup);

    /** Raises the revision of every row: what each depends on changed (the setting of reported contents). */
    void touchAll();

    /** Removes the Sanctuary's group of this id; its former position, or -1. */
    int removeGroup(@Nullable String idGroup);

    /** Removes the group of that Temple; its former position, or -1. */
    int removeGroup(String server, @Nullable String idGroup);

    /** How many groups of the list are reported. */
    int reportedCount();

    // ---- requests ----

    int requestCount();

    /** The request at this position, or {@code null} out of the list. */
    @Nullable modelRequestGroup requestAt(int position);

    /** A snapshot of the list, which can be kept: the list itself changes. */
    List<Row> requestRows();

    /** The position of the Sanctuary's request (same group, same account), or -1. */
    int indexOfRequest(modelRequestGroup request);

    /** The position of the request of that Temple ({@code ""}: the Sanctuary), or -1. */
    int indexOfRequest(String server, modelRequestGroup request);

    /**
     * Inserts at once the Sanctuary's requests the list lacks, each once.
     *
     * @return the range inserted, or {@code null} when nothing is new
     */
    @Nullable Range insertRequests(List<modelRequestGroup> toAdd, boolean atStart);

    /** The same for the requests of one Temple: a favourite's requests share the tab. */
    @Nullable Range insertRequests(String server, List<modelRequestGroup> toAdd, boolean atStart);

    /** Replaces the Sanctuary's request of the same group and account and raises its revision; its position, or -1. */
    int replaceRequest(modelRequestGroup request);

    /** The same for a request of that Temple. */
    int replaceRequest(String server, modelRequestGroup request);

    /** Removes the Sanctuary's requests to this group, from any account (it no longer exists); how many went. */
    int removeRequestsOfGroup(@Nullable String idGroup);

    /** The same for the requests to a group of one Temple. */
    int removeRequestsOfGroup(String server, @Nullable String idGroup);
}
