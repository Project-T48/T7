package com.projectt48.T7.chat;

import com.projectt48.T6.model.modelKeyGroupUser;
import com.projectt48.T7.internal.chat.GroupKeyMerge;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * The keys of the groups of the Sanctuary kept on the device.
 *
 * <p>Defect D13 (tests of 2026-11-24): HiF answers each registration with the keys of the groups of that registration
 * only. The device replaced its whole list with them: registering one more group erased the key of every other group.
 * The keys received now join those kept: a key replaces the one of the same group, the others stay. A group the account
 * leaves loses its key through {@link GroupForgetting#withoutKey}.
 *
 * <p>T8 {@code session.GroupKeys} before phase 2 of HiF T8-VERS-T7.md.
 */
public interface GroupKeys {

    /**
     * The list to keep, and what the merge did, for the journal.
     *
     * @param keys     the keys kept and received, one per group: the kept order, then the new groups in received order
     * @param received the keys received that name a group
     * @param replaced those that replaced the key of a group already kept
     * @param added    those of a group not kept before
     */
    record Merge(ArrayList<modelKeyGroupUser> keys, int received, int replaced, int added) {
    }

    /**
     * The keys received joined to those kept. A key without a group is dropped on both sides: the lookup by group can
     * never find it. Two keys of the same group in the answer: the last one wins.
     */
    static Merge merged(@Nullable List<modelKeyGroupUser> kept, @Nullable List<modelKeyGroupUser> received) {
        return GroupKeyMerge.merged(kept, received);
    }
}
