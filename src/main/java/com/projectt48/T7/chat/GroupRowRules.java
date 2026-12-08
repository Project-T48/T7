package com.projectt48.T7.chat;

import com.projectt48.T6.model.modelGroup;
import com.projectt48.T7.internal.chat.GroupRowChecks;
import org.jspecify.annotations.Nullable;

/**
 * What a row of a followed group offers, decided without a view.
 *
 * <p>T8 {@code adapter.GroupRowRules} before phase 2 of HiF T8-VERS-T7.md.
 */
public interface GroupRowRules {

    /**
     * True when the account created this private group: its row offers « Supprimer ce groupe » instead of « Quitter »
     * (defect D18 of the tests of 2026-11-25, owner's choice: the creator of a private group deletes it, they do not
     * leave it). HiF refuses the departure all the same. Never for a conversation between two accounts: both leave it.
     *
     * @param me the account's id on the group's Temple
     */
    static boolean creatorOfPrivate(@Nullable modelGroup group, @Nullable String me) {
        return GroupRowChecks.creatorOfPrivate(group, me);
    }
}
