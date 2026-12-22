/*
 *
 */
package com.projectt48.T7.interfaces;

import com.projectt48.T6.model.modelAlert;
import com.projectt48.T6.enums.enumWs;
import com.projectt48.T6.model.modelDeletedWs;
import com.projectt48.T6.model.modelGroup;
import com.projectt48.T6.model.modelInfoWs;
import com.projectt48.T6.model.modelKeyPrivateUser;
import com.projectt48.T6.model.modelMessageWs;
import com.projectt48.T6.model.modelRegisteredGroupsWs;
import com.projectt48.T6.model.modelRemovedUserForGroupWs;
import com.projectt48.T6.model.modelReportedWsResponse;
import com.projectt48.T6.model.modelRequestGroupUserWs;
import com.projectt48.T6.model.modelUserUpdate;
import com.projectt48.T6.model.modelUserWs;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * What the application wants to know of the real-time stream.
 *
 * <p>All the methods have an empty body: an application only implements the events that concern it. A conversation
 * screen only listens to messages; a notification service only listens to what arrives when the application is in the
 * background.
 *
 * <p><strong>These methods are called from the transport's thread</strong>, never from the interface's. This is
 * deliberate: T7 does not know the notion of a « display thread », which exists neither in the same way nor under the
 * same name from one host to another. It is up to the application to switch where needed — {@code runOnUiThread} on
 * Android, {@code UI.access} under Vaadin.
 */
public interface streamListener {

    /** The connection is established and the server has answered. */
    default void onOpen() {
    }

    /**
     * HiF greeted a numbered connection (the resume, HiF 2.0.0-beta-36), before any other frame of it.
     *
     * <p>{@code resumed} true: the stream goes on from where the last connection stopped — the frames missed during
     * the cut follow, and what this side sent without an answer was sent again; there is nothing to read again.
     * False: a new stream (a first connection, or a cut too long or too busy for HiF to keep what was missed): the
     * application reads again what it shows, as after any loss. Also called with false, exceptionally, when frames
     * turn out to be missing in a numbered stream. A HiF without the resume never calls it.
     */
    default void onResume(boolean resumed) {
    }

    /**
     * The session's private key, the first message sent by the server after the opening. It carries the functional
     * keys that authorise the following sendings.
     */
    default void onPrivateKey(modelKeyPrivateUser key) {
    }

    /**
     * A message has arrived in a group.
     *
     * <p>Six flags end up here — an ordinary message, its edit, a point added or removed, a call in progress or
     * ended. The flag is given because it changes what the application does with it, and because it cannot be found
     * anywhere in the payload.
     */
    default void onMessage(enumWs flag, modelMessageWs message) {
    }

    /** A group has been created. */
    default void onNewGroup(modelGroup groupe) {
    }

    /** The groups and their keys, after a registration request. */
    default void onRegisteredGroups(modelRegisteredGroupsWs groups) {
    }

    /**
     * A user has withdrawn from groups, or been removed from them — ordinary disconnection, dropped connection, or
     * explicit withdrawal. All three arrive here.
     */
    default void onUserRemoved(modelRemovedUserForGroupWs retrait) {
    }

    /**
     * Public profiles have just been transmitted, in answer to a registration request.
     *
     * <p>This message is the only one whose payload travels in the header rather than beside it: the server puts it
     * in {@code usersWs}. T7 takes it out of there so that the application does not have to know this exception.
     */
    default void onRegisteredUsers(List<modelUserWs> users) {
    }

    /** A report concerns the signed-in user. */
    default void onReport(modelReportedWsResponse signalement) {
    }

    /** A profile has changed. */
    default void onUserUpdate(modelUserUpdate miseAJour) {
    }

    /** A request for an action on a private group — invitation, ban. */
    default void onPrivateGroupAction(modelRequestGroupUserWs demande) {
    }

    /**
     * A message was deleted by its author (the {@code deleteMessage} route), possibly from another of
     * this account's devices.
     *
     * <p>The application drops the message from its memory and from the screen of that group; there is
     * nothing to show in its place. The event carries identifiers and the moment of the deletion, never
     * the content. A member who was not connected when it was sent does not receive it: the message is
     * absent after the next reload. The files of the message now answer 404.
     */
    default void onMessageDeleted(modelDeletedWs deleted) {
    }

    /**
     * A group was deleted by its creator (the {@code deleteGroup} route), possibly from another of
     * this account's devices. {@code deleted.getIdMessage()} is {@code null}.
     *
     * <p>The application drops the group and everything it holds (messages, keys, counters) and leaves
     * its screen if it is open. Same delivery rules as {@link #onMessageDeleted}.
     */
    default void onGroupDeleted(modelDeletedWs deleted) {
    }

    /**
     * An event of which T7 has no typed form, or that it could not read.
     *
     * <p>Nothing is lost silently: the header and the raw payload are passed on as they are, so that the application
     * can trace what it received rather than discover a gap.
     *
     * <p>{@code flag} is {@code null} when the server sent a flag this version does not know (an event more recent
     * than T6): this is not an error, the stream goes on.
     */
    default void onUnknownEvent(enumWs flag, modelInfoWs header, @Nullable String payload) {
    }

    /**
     * An alert of the alerts channel, as it arrived: its signature is not verified yet. The application verifies it
     * with the key of its type ({@code alerts.verified}) before acting.
     */
    default void onAlert(modelAlert alert) {
    }

    /** The connection has closed. */
    default void onClose(int code, String reason) {
    }

    /** A transport error, or an unreadable payload. */
    default void onError(Throwable cause) {
    }

    /**
     * The stream cannot open because the session is lost for good: the server refused it and the renewal token was
     * missing or was refused. There is nothing to retry — the user must sign in again. (A refused session that T7 was
     * able to reopen arrives through {@link #onError}: the next attempt will go through with the new session.)
     */
    default void onSessionLost() {
    }
}
