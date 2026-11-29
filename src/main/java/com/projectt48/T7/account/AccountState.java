package com.projectt48.T7.account;

import com.projectt48.T6.model.modelCircle;
import com.projectt48.T6.model.modelCircleRights;
import com.projectt48.T7.api.clientT7;
import com.projectt48.T7.chat.UserDirectory;
import com.projectt48.T7.host.Journal;
import com.projectt48.T7.internal.account.AccountLedger;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * The state of the account logged in (HiF T8-VERS-T7.md, phase 5): its circle rights and its points, read again on
 * HiF, the only source of these values (POINTS-V2.md §6), and the circle rule of any account.
 *
 * <p>Read again at startup, after a purchase, when the stream announces a change of circle and at each new stream. The
 * points follow the rights: a circle that changed without the points showed the new circle with the old balance (defect
 * D1 of the tests of 2026-11-23). The readings block: never on the host's display thread. A failure keeps the values
 * already known.
 *
 * <p>T8 {@code CircleRightsSync}, the reading part of {@code fonctionCompilCircleRule} and
 * {@code AccountData.shouldPurgeOnLogin} before phase 5. The values stay in the host's storage until phase 8.
 */
public interface AccountState {

    /** The tag of the account's journal (T8 {@code CircleRightsSync} before phase 5). */
    String TAG = "CircleRightsSync";

    /** Where the host keeps the account's values (its preferences, until phase 8 of HiF T8-VERS-T7.md). */
    interface Keeper {

        /** The account logged in; {@code null} or empty when none. */
        @Nullable String account();

        /** The rights HiF last computed for the account logged in; {@code null} before. */
        @Nullable modelCircleRights rights();

        void rights(modelCircleRights rights);

        void points(double points);

        /** The catalogue of the circles, the same for every account; {@code null} before it was received. */
        @Nullable List<modelCircle> circles();
    }

    /**
     * @param rightsChanged told after new rights were kept (the real-time connections follow the circle)
     */
    static AccountState create(Keeper keeper, Journal journal, Runnable rightsChanged) {
        return new AccountLedger(keeper, journal, rightsChanged);
    }

    /**
     * Must the data of the previous account be erased when this one logs in? A voluntary logout already erased
     * everything; but an expired session keeps the local profile, and perhaps another person logs in next: they must
     * not inherit the groups, the address or the keys of the first. Logging the <em>same</em> account in again touches
     * nothing; an answer without id proves nothing.
     *
     * @param previous the account whose data is on the device, empty when none
     * @param next     the account logging in
     */
    static boolean shouldPurgeOnLogin(@Nullable String previous, @Nullable String next) {
        return AccountLedger.shouldPurgeOnLogin(previous, next);
    }

    /**
     * The rights, then the points: both come from the same computation of HiF (D1).
     *
     * @return true when HiF gave the rights and they are kept
     */
    boolean refresh(clientT7 client, @Nullable String idUser);

    /**
     * The rights alone, for a caller that has just read the points itself (the load that follows the login).
     *
     * @return true when HiF gave the rights and they are kept
     */
    boolean refreshRights(clientT7 client, @Nullable String idUser);

    /**
     * The points alone, as HiF last computed them. HiF announces a change of circle, never a change of points (a vote,
     * a reward): the main screen also reads them at each turn of its timer.
     *
     * @return true when HiF gave the points and they are kept
     */
    boolean refreshPoints(clientT7 client, @Nullable String idUser);

    /**
     * The circle rule of an account: the full rights for the account logged in, what its profile says for another.
     * The profile is asked of {@code users} (and fetched when unknown).
     */
    CircleRule rule(UserDirectory users, @Nullable String idUser);

    /**
     * How long an author's messages show, as {@link CircleRule#timeDisplay()}, without reading the catalogue: each row
     * of the chat asks it.
     */
    long timeDisplayOf(UserDirectory users, @Nullable String idUser);
}
