package com.projectt48.T7.chat;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * What an account asks HiF to export (HiF EXPORT.md): the owner's {@code exportGroup(idGroups, includeNoUserContent,
 * exportFormat)} and his choice about the thirteenth circle. The account is the session's: HiF never takes it from the
 * request.
 *
 * @param idGroups               the groups, in the order wanted; empty means every group of the account (created,
 *                               followed or written in), found by HiF, groups never opened on this device included
 * @param includeNoUserContent   add what the account did not write: the messages of the other members, and the members
 *                               of the groups it manages
 * @param include13CircleContent add the content of the thirteenth circle (banished authors, reported groups)
 * @param format                 the format of the files
 */
public record GroupExportRequest(List<String> idGroups, boolean includeNoUserContent, boolean include13CircleContent,
                                 GroupExportFormat format) {

    /** Most groups one request may name; HiF refuses more. Asking for every group has no limit. */
    public static final int MAX_GROUPS = 500;

    public GroupExportRequest {
        final LinkedHashSet<String> distinct = new LinkedHashSet<>();
        if (idGroups != null) {
            for (String id : idGroups) {
                if (id != null && !id.isBlank()) distinct.add(id.strip());
            }
        }
        idGroups = List.copyOf(new ArrayList<>(distinct));
        if (format == null) format = GroupExportFormat.JSON;
    }

    /** Every group of the account. */
    public static GroupExportRequest everyGroup(boolean includeNoUserContent, boolean include13CircleContent,
                                                GroupExportFormat format) {
        return new GroupExportRequest(List.of(), includeNoUserContent, include13CircleContent, format);
    }

    /** No group named: HiF finds every group of the account. */
    public boolean allGroups() {
        return idGroups.isEmpty();
    }
}
