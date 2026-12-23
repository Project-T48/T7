package com.projectt48.T7.account;

import com.projectt48.T7.internal.account.SpaceTable;
import com.projectt48.T6.model.modelCircleRights;
import com.projectt48.T6.model.modelGroup;
import org.jspecify.annotations.Nullable;

/**
 * The rights of the account logged in inside one group (owner, 2026-12-23, HiF SUIVIS-ESPACES.md): in its own personal
 * space those of the Masters, whatever its circle and even in the 13th circle; everywhere else those of its circle. The
 * members of a space write there with the rights of their own circle. HiF gives both ({@code modelCircleRights.space}) and
 * applies them anyway.
 */
public interface SpaceRights {

    /** Is this group the personal space of this account? */
    static boolean ownedBy(@Nullable String idUser, @Nullable modelGroup group) {
        return SpaceTable.ownedBy(idUser, group);
    }

    /** The rights in this group; those of the circle from a HiF that does not give those of the space. */
    static @Nullable modelCircleRights in(@Nullable modelCircleRights rights, @Nullable String idUser,
                                                 @Nullable modelGroup group) {
        return SpaceTable.in(rights, idUser, group);
    }

    /**
     * How long the messages of this author show in this group, in milliseconds: in its own space, as long as those of the
     * Masters. That time is the same for every account, so the rights of the account logged in give it.
     *
     * @param elsewhere how long they show in any other group ({@link AccountState#timeDisplayOf})
     */
    static long timeDisplayIn(@Nullable modelCircleRights rights, @Nullable String idAuthor,
                                     @Nullable modelGroup group, long elsewhere) {
        return SpaceTable.timeDisplayIn(rights, idAuthor, group, elsewhere);
    }
}
