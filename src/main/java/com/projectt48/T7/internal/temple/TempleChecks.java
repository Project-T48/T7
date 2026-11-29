package com.projectt48.T7.internal.temple;

import com.projectt48.T6.enums.enumRefActionGroupSuivi;
import com.projectt48.T6.enums.enumWs;
import com.projectt48.T6.model.modelGroup;
import com.projectt48.T6.model.modelRemovedUserForGroupWs;
import com.projectt48.T6.model.modelRequestGroup;
import com.projectt48.T6.model.modelUserWs;
import com.projectt48.T7.temple.TempleRules;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.Predicate;

/** The checks behind {@link TempleRules}. */
public final class TempleChecks {

    private TempleChecks() {
    }

    public static boolean followed(@Nullable modelGroup group, @Nullable String me) {
        return group != null && group.getIdGroup() != null && group.getInfoUser() != null
                && enumRefActionGroupSuivi.suivi.equals(group.getInfoUser().getUserStatus(me));
    }

    public static boolean ownDeparture(@Nullable modelRemovedUserForGroupWs removed, @Nullable String me) {
        return removed != null && Objects.equals(me, removed.getIdUser());
    }

    public static boolean createdByMe(@Nullable modelGroup group, @Nullable String me) {
        return group != null && Objects.equals(me, group.getIdUser());
    }

    public static modelRequestGroup ownRequest(String idGroup, String idUser, long date) {
        final modelRequestGroup request = new modelRequestGroup();
        request.setIdGroup(idGroup);
        request.setIdUserRequest(idUser);
        request.setRefActionGroupSuivi(enumRefActionGroupSuivi.request);
        request.setDateRequest(date);
        return request;
    }

    public static modelRequestGroup followedRow(modelGroup group, @Nullable String me) {
        final modelRequestGroup followed = new modelRequestGroup();
        followed.setIdGroup(group.getIdGroup());
        followed.setIdUserRequest(me);
        followed.setRefActionGroupSuivi(enumRefActionGroupSuivi.suivi);
        followed.setDateRequest(group.getDate());
        return followed;
    }

    public static List<modelUserWs> usable(@Nullable List<modelUserWs> users) {
        final List<modelUserWs> kept = new ArrayList<>();
        if (users == null) return kept;
        for (modelUserWs user : users) if (user != null && user.getIdUser() != null) kept.add(user);
        return kept;
    }

    public static List<modelUserWs> photosToFetch(List<modelUserWs> received,
                                                  Function<String, @Nullable modelUserWs> known,
                                                  Predicate<String> hasAvatar) {
        final List<modelUserWs> toFetch = new ArrayList<>();
        for (modelUserWs user : received) {
            if (user.getPhotoUser() == null || user.getPhotoUser().isEmpty()) continue;
            final @Nullable modelUserWs before = known.apply(user.getIdUser());
            if (before == null || !user.getPhotoUser().equals(before.getPhotoUser())
                    || !hasAvatar.test(user.getIdUser())) {
                toFetch.add(user);
            }
        }
        return toFetch;
    }

    public static boolean murmurFrame(@Nullable enumWs flag) {
        return flag == enumWs.presCallMessageWs || flag == enumWs.removePresCallMessageWs;
    }
}
