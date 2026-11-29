package com.projectt48.T7.temple;

import com.projectt48.T6.enums.enumWs;
import com.projectt48.T6.model.modelGroup;
import com.projectt48.T6.model.modelRemovedUserForGroupWs;
import com.projectt48.T6.model.modelRequestGroup;
import com.projectt48.T6.model.modelUserWs;
import com.projectt48.T7.internal.temple.TempleChecks;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * What the events of a Temple's stream mean for the account's groups and profiles, decided without a device (HiF
 * T8-VERS-T7.md, phase 3). The host applies them: it keeps the groups, draws the rows, fetches the photos.
 *
 * <p>T8 {@code webSocketHiF} (its listener and its group methods) before phase 3 of HiF T8-VERS-T7.md.
 */
public interface TempleRules {

    /**
     * A group of a registration the account follows: it is connected, and shows in « Suivi » only (G7 of the tests of
     * 2026-11-24).
     *
     * @param me the account's id on that Temple
     */
    static boolean followed(@Nullable modelGroup group, @Nullable String me) {
        return TempleChecks.followed(group, me);
    }

    /**
     * A departure of the account itself (defect D4 of the tests of 2026-11-23): a device's own departure is never
     * announced to it, it ends with its stream; one of its account comes from another of its devices, and removing the
     * groups emptied this device's bubble while it still showed them. Ignored.
     */
    static boolean ownDeparture(@Nullable modelRemovedUserForGroupWs removed, @Nullable String me) {
        return TempleChecks.ownDeparture(removed, me);
    }

    /**
     * A new group the account created, announced to its other devices (defect D11 of the tests of 2026-11-24): it is
     * kept there as on the device that created it, or a request to it showed an empty row.
     */
    static boolean createdByMe(@Nullable modelGroup group, @Nullable String me) {
        return TempleChecks.createdByMe(group, me);
    }

    /**
     * The row of the account's own request to enter a private group, which HiF just recorded (defect D10 of the tests
     * of 2026-11-24): it joins « Demandes » until the creator answers.
     */
    static modelRequestGroup ownRequest(String idGroup, String idUser, long date) {
        return TempleChecks.ownRequest(idGroup, idUser, date);
    }

    /** The row « Suivi » of a group the account created (defect D11 of the tests of 2026-11-24). */
    static modelRequestGroup followedRow(modelGroup group, @Nullable String me) {
        return TempleChecks.followedRow(group, me);
    }

    /** The profiles worth keeping from an answer: the missing ones and those without id are left out. */
    static List<modelUserWs> usable(@Nullable List<modelUserWs> users) {
        return TempleChecks.usable(users);
    }

    /**
     * The profiles whose photo must be fetched: those with a photo that are unknown, whose photo changed, or whose
     * avatar is missing. Compared before the profiles are kept: afterwards a profile would be its own witness and no
     * photo would ever seem changed.
     *
     * @param known     the profile known before, by id
     * @param hasAvatar whether the avatar of an id is held
     */
    static List<modelUserWs> photosToFetch(List<modelUserWs> received, Function<String, @Nullable modelUserWs> known,
                                           Predicate<String> hasAvatar) {
        return TempleChecks.photosToFetch(received, known, hasAvatar);
    }

    /** A frame of the Murmur (« il écrit ») carries no group: it only concerns the open conversation. */
    static boolean murmurFrame(@Nullable enumWs flag) {
        return TempleChecks.murmurFrame(flag);
    }
}
