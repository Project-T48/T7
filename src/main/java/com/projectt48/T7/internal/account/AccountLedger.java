package com.projectt48.T7.internal.account;

import com.projectt48.T6.model.modelCircleRights;
import com.projectt48.T6.model.modelUserWs;
import com.projectt48.T7.account.AccountState;
import com.projectt48.T7.account.CircleRule;
import com.projectt48.T7.api.clientT7;
import com.projectt48.T7.chat.UserDirectory;
import com.projectt48.T7.host.Journal;
import com.projectt48.T7.internal.host.Journals;
import com.projectt48.T7.records.result;
import org.jspecify.annotations.Nullable;

/** The {@link AccountState}: T8's {@code CircleRightsSync} before phase 5 of HiF T8-VERS-T7.md. */
public final class AccountLedger implements AccountState {

    /** What the account's values are read from: a client of HiF, a fake in the tests. */
    interface Reader {
        result<modelCircleRights> rights(String idUser);

        result<Double> points(String idUser);

        static Reader of(clientT7 client) {
            return new Reader() {
                @Override
                public result<modelCircleRights> rights(String idUser) {
                    return client.server().rights(idUser);
                }

                @Override
                public result<Double> points(String idUser) {
                    return client.users().points(idUser);
                }
            };
        }
    }

    private final Keeper keeper;
    private final Journal journal;
    private final Runnable rightsChanged;

    public AccountLedger(Keeper keeper, Journal journal, Runnable rightsChanged) {
        this.keeper = keeper;
        this.journal = journal;
        this.rightsChanged = rightsChanged;
    }

    public static boolean shouldPurgeOnLogin(@Nullable String previous, @Nullable String next) {
        if (previous == null || previous.isEmpty()) return false;
        // an answer without id does not prove it is another account
        if (next == null || next.isEmpty()) return false;
        return !previous.equals(next);
    }

    @Override
    public boolean refresh(clientT7 client, @Nullable String idUser) {
        return refresh(Reader.of(client), idUser);
    }

    @Override
    public boolean refreshRights(clientT7 client, @Nullable String idUser) {
        return refreshRights(Reader.of(client), idUser);
    }

    @Override
    public boolean refreshPoints(clientT7 client, @Nullable String idUser) {
        return refreshPoints(Reader.of(client), idUser);
    }

    boolean refresh(Reader reader, @Nullable String idUser) {
        final boolean rights = refreshRights(reader, idUser);
        // the points follow the rights, even when the rights could not be read (D1)
        refreshPoints(reader, idUser);
        return rights;
    }

    boolean refreshRights(Reader reader, @Nullable String idUser) {
        if (idUser == null || idUser.isEmpty()) return false;
        final result<modelCircleRights> rights = reader.rights(idUser);
        if (!rights.successful() || rights.value() == null) {
            Journals.warn(journal, TAG, "droits de cercle non relus : " + rights.reason(), null);
            return false;
        }
        keeper.rights(rights.value());
        // the real-time connections follow the circle: fewer leaves the last favourites on HTTP
        rightsChanged.run();
        return true;
    }

    boolean refreshPoints(Reader reader, @Nullable String idUser) {
        if (idUser == null || idUser.isEmpty()) return false;
        final result<Double> points = reader.points(idUser);
        if (!points.successful() || points.value() == null) {
            Journals.warn(journal, TAG, "points non relus : " + points.reason(), null);
            return false;
        }
        keeper.points(points.value());
        return true;
    }

    /** The rights of {@code idUser} when it is the account logged in. */
    private @Nullable modelCircleRights rightsOf(@Nullable String idUser) {
        return idUser != null && idUser.equals(keeper.account()) ? keeper.rights() : null;
    }

    @Override
    public CircleRule rule(UserDirectory users, @Nullable String idUser) {
        return new CircleTable(users.await(idUser), keeper.circles(), rightsOf(idUser));
    }

    @Override
    public long timeDisplayOf(UserDirectory users, @Nullable String idUser) {
        final @Nullable modelCircleRights rights = rightsOf(idUser);
        if (rights != null) return rights.timeDisplay();
        final @Nullable modelUserWs user = users.await(idUser);
        return user != null ? user.getTimeDisplay() : 0;
    }
}
