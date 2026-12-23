package com.projectt48.T7.internal.account;

import com.projectt48.T6.model.modelCircleRights;
import com.projectt48.T6.model.modelGroup;
import org.jspecify.annotations.Nullable;

/** The computation behind {@code com.projectt48.T7.account.SpaceRights}. */
public final class SpaceTable {

    private SpaceTable() {
    }

    public static boolean ownedBy(@Nullable String idUser, @Nullable modelGroup group) {
        return idUser != null && group != null && idUser.equals(group.getSpaceOf());
    }

    public static @Nullable modelCircleRights in(@Nullable modelCircleRights rights, @Nullable String idUser,
                                                 @Nullable modelGroup group) {
        return rights != null && rights.space() != null && ownedBy(idUser, group) ? rights.space() : rights;
    }

    public static long timeDisplayIn(@Nullable modelCircleRights rights, @Nullable String idAuthor,
                                     @Nullable modelGroup group, long elsewhere) {
        return rights != null && rights.space() != null && ownedBy(idAuthor, group) ? rights.space().timeDisplay() : elsewhere;
    }
}
