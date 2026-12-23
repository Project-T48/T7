package com.projectt48.T7.account;

import com.projectt48.T6.model.modelGroup;
import com.projectt48.T6.model.modelCircle;
import com.projectt48.T6.model.modelCircleRights;
import com.projectt48.T7.api.clientT7;
import com.projectt48.T7.chat.UserDirectory;
import com.projectt48.T7.host.Journal;
import com.projectt48.T7.host.Store;
import com.projectt48.T7.internal.account.AccountLedger;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.function.Supplier;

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
 * {@code AccountData.shouldPurgeOnLogin} before phase 5. Since phase 8, T7 keeps the values in the host's
 * {@link Store}, under {@link #RIGHTS_KEY}, {@link #POINTS_KEY} and {@link #CIRCLES_KEY}: the rights and the points are
 * the account's (the host erases them at logout), the catalogue of the circles is the server's.
 */
public interface AccountState {

    /** The tag of the account's journal (T8 {@code CircleRightsSync} before phase 5). */
    String TAG = "CircleRightsSync";

    /** The key of the rights HiF last computed for the account logged in: an account's value. */
    String RIGHTS_KEY = "accountRights";

    /** The key of the account's balance of points: an account's value. */
    String POINTS_KEY = "accountPoints";

    /** The key of the catalogue of the circles, the same for every account: the server's value. */
    String CIRCLES_KEY = "circles";

    /**
     * @param store         where the values are kept (phase 8)
     * @param account       the account logged in; {@code null} or empty when none
     * @param rightsChanged told after new rights were kept (the real-time connections follow the circle)
     */
    static AccountState create(Store store, Supplier<@Nullable String> account, Journal journal,
                               Runnable rightsChanged) {
        return new AccountLedger(store, account, journal, rightsChanged);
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
     * The same in this group: in its own personal space, the account logged in has the rights of the Masters
     * ({@link SpaceRights}).
     */
    CircleRule ruleIn(UserDirectory users, @Nullable String idUser, @Nullable modelGroup group);

    /**
     * How long an author's messages show, as {@link CircleRule#timeDisplay()}, without reading the catalogue: each row
     * of the chat asks it.
     */
    long timeDisplayOf(UserDirectory users, @Nullable String idUser);

    /** The rights HiF last computed for the account logged in; {@code null} before. */
    @Nullable modelCircleRights rights();

    /** The account's balance of points as last read; {@code 0} before. */
    double points();

    /** Keeps a balance read by another call (the startup, the Exodus screen). */
    void points(double points);

    /** The catalogue of the circles; empty before it was received. */
    List<modelCircle> circles();

    /** Keeps the catalogue of the circles the server gave. */
    void circles(List<modelCircle> circles);
}
