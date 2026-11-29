package com.projectt48.T7.internal.temple;

import com.projectt48.T6.enums.enumRefActionGroupSuivi;
import com.projectt48.T6.enums.enumTypeGroup;
import com.projectt48.T6.model.modelGroup;
import com.projectt48.T6.model.modelRequestGroup;
import com.projectt48.T7.chat.TempleKey;
import com.projectt48.T7.temple.ShrineLists;
import com.projectt48.T7.temple.ShrineRules;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The rules behind {@link ShrineRules}. */
public final class ShrineChoices {

    private ShrineChoices() {
    }

    public static boolean canAdd(List<String> favourites, int allowed) {
        return favourites.size() < Math.max(0, allowed);
    }

    public static List<String> toggle(List<String> favourites, String server, int allowed) {
        final String id = TempleKey.server(server);
        final List<String> next = new ArrayList<>(favourites);
        if (next.remove(id)) return next;
        if (canAdd(favourites, allowed)) next.add(id);
        return next;
    }

    public static List<String> live(@Nullable List<String> favourites, Collection<String> instances, int allowed) {
        final List<String> live = new ArrayList<>();
        if (favourites == null) return live;
        final List<String> known = new ArrayList<>();
        for (String instance : instances) known.add(TempleKey.server(instance));
        for (String favourite : favourites) {
            if (live.size() >= Math.max(0, allowed)) break;
            if (favourite == null) continue;
            final String id = TempleKey.server(favourite);
            if (known.contains(id) && !live.contains(id)) live.add(id);
        }
        return live;
    }

    public static boolean chosen(@Nullable List<String> favourites, String server) {
        if (favourites == null) return false;
        final String id = TempleKey.server(server);
        for (String favourite : favourites) if (favourite != null && TempleKey.server(favourite).equals(id)) return true;
        return false;
    }

    public static ShrineLists split(String server, String idUser, @Nullable List<modelGroup> followed,
                                    @Nullable List<modelRequestGroup> ties, @Nullable List<modelGroup> most) {
        final List<modelGroup> follows = new ArrayList<>();
        if (followed != null) {
            for (modelGroup group : followed) {
                if (group == null || group.getIdGroup() == null) continue;
                // « never » is what the model says when HiF gave no status for the account: the group is listed as
                // followed; a request, a ban or a refusal is not
                final @Nullable enumRefActionGroupSuivi status = group.getInfoUser() == null ? null
                        : group.getInfoUser().getUserStatus(idUser);
                if (status == null || status == enumRefActionGroupSuivi.suivi || status == enumRefActionGroupSuivi.never) {
                    follows.add(group);
                }
            }
        }
        final List<modelGroup> publics = new ArrayList<>();
        final List<modelGroup> protecteds = new ArrayList<>();
        final List<modelGroup> privates = new ArrayList<>();
        // G7 (tests of 2026-11-24): a followed group shows in « Suivi » only, not in its type tab as well
        final Set<String> followedIds = new HashSet<>();
        for (modelGroup group : follows) followedIds.add(group.getIdGroup());
        if (most != null) {
            for (modelGroup group : most) {
                if (group == null || group.getIdGroup() == null || followedIds.contains(group.getIdGroup())) continue;
                final @Nullable enumTypeGroup type = group.getTypeGroup();
                if (type == enumTypeGroup.Private) privates.add(group);
                else if (type == enumTypeGroup.Protected) protecteds.add(group);
                else publics.add(group);
            }
        }
        // the requests waiting for an answer, as the Sanctuary's « Demandes » shows them (an answer is the creator's)
        final List<modelRequestGroup> requests = new ArrayList<>();
        if (ties != null) {
            for (modelRequestGroup tie : ties) {
                if (tie != null && tie.getIdGroup() != null && tie.getIdUserRequest() != null
                        && tie.getRefActionGroupSuivi() == enumRefActionGroupSuivi.request) {
                    requests.add(tie);
                }
            }
        }
        final List<modelGroup> tied = new ArrayList<>();
        if (followed != null) {
            for (modelGroup group : followed) if (group != null && group.getIdGroup() != null) tied.add(group);
        }
        return new ShrineLists(TempleKey.server(server), Collections.unmodifiableList(follows),
                Collections.unmodifiableList(publics), Collections.unmodifiableList(protecteds),
                Collections.unmodifiableList(privates), Collections.unmodifiableList(requests),
                Collections.unmodifiableList(tied));
    }

    public static Map<String, enumRefActionGroupSuivi> ownTies(String idUser, @Nullable List<modelRequestGroup> ties) {
        final Map<String, enumRefActionGroupSuivi> mine = new HashMap<>();
        if (ties == null) return mine;
        for (modelRequestGroup tie : ties) {
            if (tie != null && tie.getIdGroup() != null && tie.getRefActionGroupSuivi() != null
                    && idUser.equals(tie.getIdUserRequest())) {
                mine.put(tie.getIdGroup(), tie.getRefActionGroupSuivi());
            }
        }
        return mine;
    }
}
