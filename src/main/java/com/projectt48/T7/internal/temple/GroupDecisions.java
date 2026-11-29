package com.projectt48.T7.internal.temple;

import com.projectt48.T6.enums.enumRefActionGroupSuivi;
import com.projectt48.T6.enums.enumRefReturnInsertUpdateGroupSuivi;
import com.projectt48.T6.enums.enumTypeGroup;
import com.projectt48.T6.model.modelGroup;
import com.projectt48.T6.model.modelRequestGroup;
import com.projectt48.T6.model.modelRequestGroupUserWs;
import com.projectt48.T7.temple.GroupActions;
import com.projectt48.T7.temple.GroupActions.Effect;
import com.projectt48.T7.temple.GroupActions.Told;
import org.jspecify.annotations.Nullable;

import java.util.EnumSet;
import java.util.Set;

/** The decisions behind {@link GroupActions}. */
public final class GroupDecisions {

    private GroupDecisions() {
    }

    public static enumRefReturnInsertUpdateGroupSuivi outcome(@Nullable String code) {
        if (code == null) return enumRefReturnInsertUpdateGroupSuivi.neverLand;
        try {
            return enumRefReturnInsertUpdateGroupSuivi.valueOf(code);
        } catch (IllegalArgumentException e) {
            return enumRefReturnInsertUpdateGroupSuivi.neverLand;
        }
    }

    public static Set<Effect> effects(modelGroup group, enumRefActionGroupSuivi action, @Nullable String actor,
                                      @Nullable String target, boolean sanctuary) {
        final Set<Effect> effects = EnumSet.noneOf(Effect.class);
        final boolean self = target != null && target.equals(actor);
        if (!sanctuary) {
            // a Shrine's group: its stream connects what the account itself joined; an accepted request is the
            // requester's to connect, on their own stream
            if (self) effects.add(Effect.SHRINE_TIE);
            if (self && action == enumRefActionGroupSuivi.suivi) effects.add(Effect.SHRINE_JOINED);
            return effects;
        }
        // following an open group is told to the other sessions; an action on a private group only concerns its
        // creator and the account aimed at
        if (action == enumRefActionGroupSuivi.suivi
                && (group.getTypeGroup() == enumTypeGroup.Public || group.getTypeGroup() == enumTypeGroup.Protected)) {
            effects.add(Effect.ANNOUNCE_JOIN);
        } else if (announced(group.getTypeGroup(), action, actor, target)) {
            effects.add(Effect.ANNOUNCE_PRIVATE_ACTION);
        }
        if (self && action == enumRefActionGroupSuivi.request && group.getIdGroup() != null) {
            effects.add(Effect.OWN_REQUEST_WAITS);
        }
        if (self && action == enumRefActionGroupSuivi.suivi && group.getTypeGroup() == enumTypeGroup.Private
                && target.equals(group.getIdUser())) {
            effects.add(Effect.CONNECT_OWN_PRIVATE_GROUP);
        }
        if (self && action == enumRefActionGroupSuivi.delete && group.getIdGroup() != null) effects.add(Effect.LEFT);
        return effects;
    }

    public static boolean announced(@Nullable enumTypeGroup type, @Nullable enumRefActionGroupSuivi action,
                                    @Nullable String actor, @Nullable String target) {
        if (type != enumTypeGroup.Private || action == null) return false;
        if (action == enumRefActionGroupSuivi.request) return true;
        if (actor == null || target == null || actor.equals(target)) return false;
        return action == enumRefActionGroupSuivi.suivi || action == enumRefActionGroupSuivi.banned
                || action == enumRefActionGroupSuivi.delete;
    }

    public static Told told(@Nullable String me, @Nullable modelRequestGroupUserWs action) {
        if (me == null || me.isEmpty() || action == null || action.getRefActionGroupSuivi() == null) return Told.IGNORE;
        if (action.getIdGroup() == null || action.getIdGroup().isEmpty()) return Told.IGNORE;
        final @Nullable String actor = action.getIdUserCreatorRequest();
        final @Nullable String target = action.getIdUserInsert();
        if (actor == null || target == null) return Told.IGNORE;

        final enumRefActionGroupSuivi kind = action.getRefActionGroupSuivi();
        if (me.equals(actor) && me.equals(target) && kind == enumRefActionGroupSuivi.delete) return Told.LEFT;
        if (me.equals(actor)) {
            // its own request needs nothing; its answer to someone else's request reaches its other devices
            final boolean answer = !me.equals(target) && (kind == enumRefActionGroupSuivi.suivi
                    || kind == enumRefActionGroupSuivi.banned || kind == enumRefActionGroupSuivi.delete);
            return answer ? Told.ANSWERED : Told.IGNORE;
        }
        // a request is its author's own: the account told of it is the creator of the group
        if (kind == enumRefActionGroupSuivi.request) return actor.equals(target) ? Told.REQUEST_RECEIVED : Told.IGNORE;
        if (!me.equals(target)) return Told.IGNORE;
        return switch (kind) {
            case suivi -> Told.ACCEPTED;
            case banned, delete -> Told.EXCLUDED;
            default -> Told.IGNORE;
        };
    }

    public static modelGroup joinAnnouncement(modelGroup group, long date) {
        final modelGroup announced = new modelGroup();
        announced.setIdUser(group.getIdUser());
        announced.setIdGroup(group.getIdGroup());
        announced.setName(group.getName());
        announced.getInfoUser().setNbUser(group.getInfoUser().getNbUser() + 1);
        announced.setTypeGroup(group.getTypeGroup());
        announced.setBackground(group.getBackground());
        announced.setDate(date);
        return announced;
    }

    public static modelRequestGroup joinRow(modelGroup group, long date) {
        final modelRequestGroup row = new modelRequestGroup();
        row.setIdUserRequest(group.getIdUser());
        row.setIdGroup(group.getIdGroup());
        row.setRefActionGroupSuivi(enumRefActionGroupSuivi.suivi);
        row.setDateRequest(date);
        return row;
    }

    public static modelRequestGroupUserWs privateAction(@Nullable String idGroup, @Nullable String actor,
                                                        @Nullable String target, enumRefActionGroupSuivi action,
                                                        @Nullable String key) {
        final modelRequestGroupUserWs told = new modelRequestGroupUserWs();
        told.setIdGroup(idGroup);
        told.setIdUserCreatorRequest(actor);
        told.setIdUserInsert(target);
        told.setRefActionGroupSuivi(action);
        told.setKeyRequestGroupUserWs(key);
        return told;
    }

    public static String background(@Nullable String picked) {
        return picked != null && !picked.isEmpty() ? picked : GroupActions.DEFAULT_BACKGROUND;
    }
}
