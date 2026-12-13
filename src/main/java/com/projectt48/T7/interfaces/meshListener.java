package com.projectt48.T7.interfaces;

import com.projectt48.T6.model.mesh.modelMeshCharter;
import com.projectt48.T6.model.mesh.modelMeshMessage;

/**
 * What the serverless groups report to the host (HiF SANS-SERVEUR.md), on any thread. Every method has a default: the
 * host listens to what it shows.
 */
public interface meshListener {

    /** The creator of a group invites this account: {@code mesh().accept} or {@code mesh().decline}. */
    default void onInvite(modelMeshCharter charter) {
    }

    /** A member answered this account's invitation. */
    default void onAnswer(String group, String member, boolean accepted) {
    }

    /** A group has a new charter: members in or out, or the first one. */
    default void onCharter(modelMeshCharter charter) {
    }

    /** A new message of a group, checked: signed by its author's device, the author a member. */
    default void onMessage(modelMeshMessage message) {
    }

    /** The bytes of a media message came, checked against its signed digest: the host can show it. */
    default void onMedia(String group, String author, long seq) {
    }

    /** The link with a member opened or closed. */
    default void onLink(String group, String member, boolean open) {
    }

    /**
     * This device does not hold the group any more, and deleted it: the creator took this account out
     * ({@code removed}), closed the group ({@code closed}), created another group, which makes this one silent
     * ({@code stale}), or lost the right to hold one ({@code revoked}).
     */
    default void onGone(String group, String why) {
    }

    /**
     * This account left the group from this device, or deleted it as its creator ({@code deleted}): the device does not
     * hold it any more. Bug of 2026-12-06 (owner: « après la suppression du groupe éphémère la barre du bas n'est pas
     * mise à jour »): nothing told the host, which still believed the group held.
     */
    default void onLeft(String group, boolean deleted) {
    }

    /**
     * Something that did not work, for a member or the whole group ({@code member} null): HiF refused a signal
     * ({@code charter}, {@code device}, {@code receipt}, {@code member}, {@code limit}, {@code level},
     * {@code circle13}, {@code creator}), or the link could not be made ({@code link}, {@code relay}).
     */
    default void onProblem(String group, String member, String reason) {
    }
}
