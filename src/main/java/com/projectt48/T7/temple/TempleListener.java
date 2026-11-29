package com.projectt48.T7.temple;

import com.projectt48.T6.enums.enumWs;
import com.projectt48.T6.model.modelAlert;
import com.projectt48.T6.model.modelDeletedWs;
import com.projectt48.T6.model.modelGroup;
import com.projectt48.T6.model.modelInfoWs;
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
 * What the stream of a {@link TempleSession} brings, once the session took what concerns the stream itself (its
 * opening, its keys, its end).
 *
 * <p>Called on the stream's thread, inside the session's guard: what a method throws is journaled and the stream goes
 * on. A host that touches its screens switches to its display thread itself.
 *
 * <p>The methods marked « current stream only » are not called for a stream that a newer one replaced.
 */
public interface TempleListener {

    /**
     * HiF greeted the connection (current stream only).
     *
     * @param resumed true when it took the stream up where it stopped, false for a fresh stream where everything is
     *                read again
     */
    default void onResume(boolean resumed) {
    }

    default void onAlert(modelAlert alert) {
    }

    default void onNewGroup(modelGroup group) {
    }

    /** HiF answered a registration of groups (current stream only); the session already counted the answer. */
    default void onRegisteredGroups(modelRegisteredGroupsWs registered) {
    }

    /** Someone left groups, by their own doing or because their connection dropped. */
    default void onUserRemoved(modelRemovedUserForGroupWs removed) {
    }

    default void onRegisteredUsers(List<modelUserWs> users) {
    }

    default void onMessage(enumWs flag, modelMessageWs message) {
    }

    default void onMessageDeleted(modelDeletedWs deleted) {
    }

    default void onGroupDeleted(modelDeletedWs deleted) {
    }

    default void onUserUpdate(modelUserUpdate update) {
    }

    default void onReport(modelReportedWsResponse report) {
    }

    /** An action on the membership of a private group (current stream only). */
    default void onPrivateGroupAction(modelRequestGroupUserWs request) {
    }

    /** A flag T7 cannot type: nothing is lost in silence. */
    default void onUnknownEvent(enumWs flag, modelInfoWs header, @Nullable String payload) {
    }
}
