package com.projectt48.T7.temple;

import com.projectt48.T6.enums.enumRefActionGroupSuivi;
import com.projectt48.T6.enums.enumRefReturnInsertUpdateGroupSuivi;
import com.projectt48.T6.enums.enumTypeGroup;
import com.projectt48.T6.model.modelGroup;
import com.projectt48.T6.model.modelRequestGroup;
import com.projectt48.T6.model.modelRequestGroupUserWs;
import com.projectt48.T7.api.clientT7;
import com.projectt48.T7.internal.temple.GroupDecisions;
import com.projectt48.T7.internal.temple.GroupOperations;
import org.jspecify.annotations.Nullable;

import java.util.Set;

/**
 * The actions on the groups of a Temple (HiF T8-VERS-T7.md, phase 6): join, ask, accept, banish, remove, leave, and
 * create. Each operation calls HiF and gives its answer; what an accepted action entails for the stream and the groups
 * kept is decided here, as {@link Effect}s the host applies (its storage of the groups changes place in phase 8).
 *
 * <p>The operations block: never on the host's display thread.
 *
 * <p>T8 {@code fonctionActionGroupSuivi}, {@code fonctionCreateGroup}, {@code InstanceGroupCreation} and
 * {@code PrivateGroupActions} (their decisions and their calls) before phase 6.
 */
public interface GroupActions {

    /**
     * The background of a group that has none: a default image HiF serves itself, without a token, at
     * {@code <HiF base>/RessourceDefaultT8/default_group_img.jpg}.
     */
    String DEFAULT_BACKGROUND = "/RessourceDefaultT8/default_group_img.jpg";

    /** HiF's reason for a group name (or id) already taken. */
    String NAME_TAKEN = "exist";

    /** What an action HiF accepted entails, in the order the host applies them. */
    enum Effect {
        /** A Shrine's group: the account's own tie there changes with its own action (« en attente » after a request). */
        SHRINE_TIE,
        /** A Shrine's group the account itself joined: its stream connects it and « Suivi » shows it. */
        SHRINE_JOINED,
        /** An open group the account follows: the row « Suivi » is kept and the group connected on the stream. */
        ANNOUNCE_JOIN,
        /**
         * An action on a private group told to the two accounts concerned: a request, or an acceptance, a ban or a
         * removal of another account (defect D3); the kept row takes the action.
         */
        ANNOUNCE_PRIVATE_ACTION,
        /** The account's own request joins its « Demandes », waiting for the answer (defect D10). */
        OWN_REQUEST_WAITS,
        /** The creator following their own private group connects it on the stream (defect D11). */
        CONNECT_OWN_PRIVATE_GROUP,
        /** The account left the group: it goes from the session and the bubble, back to its type tab (G7, D17). */
        LEFT
    }

    /** What an action on a private group, told by the stream, means for the account logged in (defect D3). */
    enum Told {
        /** Nothing to do: its own action, an action on someone else, or an action that is not understood. */
        IGNORE,
        /** Someone asks to enter a group the account created: the request joins « Demandes ». */
        REQUEST_RECEIVED,
        /** The creator accepted the account's request: the group joins « Suivi » and the stream connects it. */
        ACCEPTED,
        /** The account was banished from the group, or taken out of it: the group leaves « Suivi ». */
        EXCLUDED,
        /** The account itself answered a request, maybe from another of its devices: its row takes the answer. */
        ANSWERED,
        /** The account left the group, maybe from another of its devices (defect D17): taken out, silently. */
        LEFT
    }

    /**
     * What a creation ended in.
     *
     * @param refusal    {@code null} when the group is recorded; {@link #NAME_TAKEN}, or HiF's reason otherwise
     * @param background the background recorded: the one picked, or {@link #DEFAULT_BACKGROUND}
     */
    record Creation(@Nullable String refusal, String background) {
        public boolean created() {
            return refusal == null;
        }
    }

    // ---- the membership ----

    /**
     * Sends an action on the membership of a group and reads HiF's answer; a failure or an unknown answer is
     * {@code neverLand}, the default refusal.
     *
     * @param target the account aimed at
     * @param actor  the account acting (its id on that Temple)
     */
    static enumRefReturnInsertUpdateGroupSuivi membership(clientT7 client, String idGroup, String target, String actor,
                                                          enumRefActionGroupSuivi action, long date) {
        return GroupOperations.membership(client, idGroup, target, actor, action, date);
    }

    /** The same with why, for a ban or a removal: the account concerned reads it (HiF BANNISSEMENTS.md). */
    static enumRefReturnInsertUpdateGroupSuivi membership(clientT7 client, String idGroup, String target, String actor,
                                                          enumRefActionGroupSuivi action, long date,
                                                          @Nullable String reason) {
        return GroupOperations.membership(client, idGroup, target, actor, action, date, reason);
    }

    /** HiF's answer to an action, read: an unknown name is {@code neverLand}, the default refusal. */
    static enumRefReturnInsertUpdateGroupSuivi outcome(@Nullable String code) {
        return GroupDecisions.outcome(code);
    }

    /**
     * What an action HiF accepted entails.
     *
     * @param sanctuary false for a Shrine's group: nothing of the Sanctuary's stream or groups kept changes
     */
    static Set<Effect> effects(modelGroup group, enumRefActionGroupSuivi action, @Nullable String actor,
                               @Nullable String target, boolean sanctuary) {
        return GroupDecisions.effects(group, action, actor, target, sanctuary);
    }

    /**
     * Whether an action HiF just accepted on a private group is told to the stream: a request, or an acceptance, a
     * ban or a removal made on another account. Following one's own group concerns nobody else.
     */
    static boolean announced(@Nullable enumTypeGroup type, @Nullable enumRefActionGroupSuivi action,
                             @Nullable String actor, @Nullable String target) {
        return GroupDecisions.announced(type, action, actor, target);
    }

    /** What an action on a private group, told by the stream, means for {@code me}. */
    static Told told(@Nullable String me, @Nullable modelRequestGroupUserWs action) {
        return GroupDecisions.told(me, action);
    }

    /** The group announced on the stream when the account follows an open group: one member more. */
    static modelGroup joinAnnouncement(modelGroup group, long date) {
        return GroupDecisions.joinAnnouncement(group, date);
    }

    /** The row « Suivi » kept when the account follows an open group. */
    static modelRequestGroup joinRow(modelGroup group, long date) {
        return GroupDecisions.joinRow(group, date);
    }

    /** The action on a private group told to the two accounts concerned, signed with the account's key. */
    static modelRequestGroupUserWs privateAction(@Nullable String idGroup, @Nullable String actor,
                                                 @Nullable String target, enumRefActionGroupSuivi action,
                                                 @Nullable String key) {
        return GroupDecisions.privateAction(idGroup, actor, target, action, key);
    }

    // ---- the creation ----

    /** The background recorded for a group: the one picked, or {@link #DEFAULT_BACKGROUND}. */
    static String background(@Nullable String picked) {
        return GroupDecisions.background(picked);
    }

    /**
     * Is the name free on that Temple?
     *
     * @return {@code null} when free, {@link #NAME_TAKEN}, or HiF's reason when it could not say
     */
    static @Nullable String nameRefusal(clientT7 client, String name) {
        return GroupOperations.nameRefusal(client, name);
    }

    /**
     * Records the group on that Temple, its creator being {@code idUser} (the account's id THERE); then, when
     * {@code creatorFollows}, the creator follows it (a refusal leaves the group standing, followed later from its
     * card). The group's creator is set; its background is not touched.
     */
    static Creation record(clientT7 client, modelGroup group, String idUser, boolean shareCity, boolean creatorFollows) {
        return GroupOperations.record(client, group, idUser, shareCity, creatorFollows);
    }

    /** The name checked, then the group recorded: {@link #nameRefusal} then {@link #record}. */
    static Creation create(clientT7 client, modelGroup group, String idUser, boolean shareCity, boolean creatorFollows) {
        return GroupOperations.create(client, group, idUser, shareCity, creatorFollows);
    }
}
