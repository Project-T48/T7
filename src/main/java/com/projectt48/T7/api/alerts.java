package com.projectt48.T7.api;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import com.projectt48.T6.enums.enumAlertType;
import com.projectt48.T6.model.modelAlert;
import com.projectt48.T6.model.modelCircleChange;
import com.projectt48.T6.model.modelEventReminder;
import com.projectt48.T6.model.modelEventRequest;
import com.projectt48.T6.model.modelGroupDeleted;
import com.projectt48.T6.model.modelMaintenance;
import com.projectt48.T6.model.modelKeyPrivateUser;

import org.jspecify.annotations.Nullable;

/**
 * Reads the alerts of the alerts channel ({@code alertWs}): an alert is only read if its signature is the one given
 * by the key of its type among the account's private keys. An alert badly signed, of another type or without a key
 * returns nothing.
 */
public final class alerts {

    private static final Gson GSON = new Gson();

    private alerts() {
    }

    /** True if the alert is signed with the key of its type. */
    public static boolean verified(@Nullable modelAlert alert, @Nullable modelKeyPrivateUser keys) {
        return alert != null && keys != null && alert.type() != null && alert.verifiedWith(keys.alertKey(alert.type()));
    }

    /** The body of a verified {@code circleChange} alert, {@code null} otherwise. */
    public static @Nullable modelCircleChange circleChange(@Nullable modelAlert alert, @Nullable modelKeyPrivateUser keys) {
        if (alert == null || alert.type() != enumAlertType.circleChange || !verified(alert, keys)) return null;
        try {
            return GSON.fromJson(alert.body(), modelCircleChange.class);
        } catch (JsonParseException e) {
            return null;
        }
    }

    /**
     * The body of a verified {@code eventReminder} alert (an event the account is an accepted registrant of starts within
     * the hour, HiF CARTE.md §4), {@code null} otherwise.
     */
    public static @Nullable modelEventReminder eventReminder(@Nullable modelAlert alert, @Nullable modelKeyPrivateUser keys) {
        return body(alert, keys, enumAlertType.eventReminder, modelEventReminder.class);
    }

    /**
     * The body of a verified {@code eventRequest} alert (a member asks to register to an event of this account, HiF
     * CARTE.md §4.3), {@code null} otherwise.
     */
    public static @Nullable modelEventRequest eventRequest(@Nullable modelAlert alert, @Nullable modelKeyPrivateUser keys) {
        return body(alert, keys, enumAlertType.eventRequest, modelEventRequest.class);
    }

    /**
     * The body of a verified {@code eventDecision} alert (the organiser accepted or refused this account's registration,
     * or took it back, HiF CARTE.md §4.3), {@code null} otherwise.
     */
    public static @Nullable modelEventRequest eventDecision(@Nullable modelAlert alert, @Nullable modelKeyPrivateUser keys) {
        return body(alert, keys, enumAlertType.eventDecision, modelEventRequest.class);
    }

    /**
     * The body of a verified {@code maintenance} alert (HiF APRES-TESTS.md §13): when the doors close and the end told;
     * a start of 0 means called off. {@code null} when not that alert or not verified.
     */
    public static @Nullable modelMaintenance maintenance(@Nullable modelAlert alert, @Nullable modelKeyPrivateUser keys) {
        return body(alert, keys, enumAlertType.maintenance, modelMaintenance.class);
    }

    /**
     * The body of a verified {@code groupDeleted} alert (the creator deleted a group this account was a member of;
     * owner, 2026-12-01), {@code null} otherwise.
     */
    public static @Nullable modelGroupDeleted groupDeleted(@Nullable modelAlert alert, @Nullable modelKeyPrivateUser keys) {
        return body(alert, keys, enumAlertType.groupDeleted, modelGroupDeleted.class);
    }

    /**
     * The body of a verified {@code conversationRequest} alert (HiF CONVERSATIONS.md, owner 2026-12-08): someone asks
     * to talk with this account ({@code pending}), or the one asked accepted ({@code accepted}); {@code null} otherwise.
     */
    public static com.projectt48.T6.model.@Nullable modelConversationRequest conversationRequest(
            @Nullable modelAlert alert, @Nullable modelKeyPrivateUser keys) {
        return body(alert, keys, enumAlertType.conversationRequest, com.projectt48.T6.model.modelConversationRequest.class);
    }

    /**
     * The body of a verified {@code followRequest} alert (HiF SUIVIS-ESPACES.md, owner 2026-12-12): someone asks to
     * follow this account, or invites it to follow them ({@code pending}), or a request of this account was accepted
     * ({@code accepted}); {@code null} otherwise.
     */
    public static com.projectt48.T6.model.@Nullable modelFollowRequest followRequest(
            @Nullable modelAlert alert, @Nullable modelKeyPrivateUser keys) {
        return body(alert, keys, enumAlertType.followRequest, com.projectt48.T6.model.modelFollowRequest.class);
    }

    /**
     * The body of a verified {@code groupInvitation} alert (HiF SUIVIS-ESPACES.md): the creator of a group invites this
     * account ({@code pending}), or the one this account invited accepted ({@code accepted}); {@code null} otherwise.
     */
    public static com.projectt48.T6.model.@Nullable modelGroupInvitation groupInvitation(
            @Nullable modelAlert alert, @Nullable modelKeyPrivateUser keys) {
        return body(alert, keys, enumAlertType.groupInvitation, com.projectt48.T6.model.modelGroupInvitation.class);
    }

    /**
     * The body of a verified {@code followedGroup} alert (HiF SUIVIS-ESPACES.md S4): an account this account follows
     * created a group, private ones included; {@code null} otherwise.
     */
    public static com.projectt48.T6.model.@Nullable modelFollowedGroup followedGroup(
            @Nullable modelAlert alert, @Nullable modelKeyPrivateUser keys) {
        return body(alert, keys, enumAlertType.followedGroup, com.projectt48.T6.model.modelFollowedGroup.class);
    }

    private static <T> @Nullable T body(@Nullable modelAlert alert, @Nullable modelKeyPrivateUser keys,
                                        enumAlertType type, Class<T> kind) {
        if (alert == null || alert.type() != type || !verified(alert, keys)) return null;
        try {
            return GSON.fromJson(alert.body(), kind);
        } catch (JsonParseException e) {
            return null;
        }
    }
}
