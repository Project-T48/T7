package com.projectt48.T7.internal.account;

import com.projectt48.T6.model.modelGroup;
import com.projectt48.T7.account.SpaceRights;
import com.projectt48.T6.model.modelCircle;
import com.projectt48.T6.model.modelCircleRights;
import com.projectt48.T6.model.modelUserWs;
import com.projectt48.T7.account.AccountState;
import com.projectt48.T7.account.CircleRule;
import com.projectt48.T7.api.clientT7;
import com.projectt48.T7.chat.UserDirectory;
import com.projectt48.T7.host.Journal;
import com.projectt48.T7.host.Store;
import com.projectt48.T7.internal.host.Journals;
import com.projectt48.T7.records.result;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.function.Supplier;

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

    /** Where the account's values are kept: the host's store ({@link StoredAccount}), a fake in the tests. */
    interface Keeper {

        /** The account logged in; {@code null} or empty when none. */
        @Nullable String account();

        @Nullable modelCircleRights rights();

        void rights(modelCircleRights rights);

        double points();

        void points(double points);

        List<modelCircle> circles();

        void circles(List<modelCircle> circles);
    }

    private final Keeper keeper;
    private final Journal journal;
    private final Runnable rightsChanged;

    public AccountLedger(Store store, Supplier<@Nullable String> account, Journal journal, Runnable rightsChanged) {
        this(new StoredAccount(store, account, journal), journal, rightsChanged);
    }

    AccountLedger(Keeper keeper, Journal journal, Runnable rightsChanged) {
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
        // an answer without the held circle (HiF cut from its base, a session being renewed) is no news: the rights
        // kept stay, or the account's circle vanished from every screen until the next good answer (owner, 2026-12-06:
        // « perdre la connexion au serveur fait perdre les données (cercle user) lors des réactualisations »)
        final @Nullable modelCircleRights kept = keeper.rights();
        if (keepsCircle(kept, rights.value())) {
            Journals.warn(journal, TAG, "droits reçus sans cercle tenu : les droits gardés (cercle " + kept.idCircle()
                    + ") restent", null);
            return false;
        }
        keeper.rights(rights.value());
        // the real-time connections follow the circle: fewer leaves the last favourites on HTTP
        rightsChanged.run();
        return true;
    }

    /** True when {@code received} has no held circle while {@code kept} has one: the kept rights stay. */
    static boolean keepsCircle(@Nullable modelCircleRights kept, modelCircleRights received) {
        return kept != null && notEmpty(kept.idCircle()) && !notEmpty(received.idCircle());
    }

    private static boolean notEmpty(@Nullable String value) {
        return value != null && !value.isBlank();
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
    public CircleRule ruleIn(UserDirectory users, @Nullable String idUser, @Nullable modelGroup group) {
        return new CircleTable(users.await(idUser), keeper.circles(), SpaceRights.in(rightsOf(idUser), idUser, group));
    }

    @Override
    public long timeDisplayOf(UserDirectory users, @Nullable String idUser) {
        final @Nullable modelCircleRights rights = rightsOf(idUser);
        if (rights != null) return rights.timeDisplay();
        final @Nullable modelUserWs user = users.await(idUser);
        return user != null ? user.getTimeDisplay() : 0;
    }

    @Override
    public @Nullable modelCircleRights rights() {
        return keeper.rights();
    }

    @Override
    public double points() {
        return keeper.points();
    }

    @Override
    public void points(double points) {
        keeper.points(points);
    }

    @Override
    public List<modelCircle> circles() {
        return keeper.circles();
    }

    @Override
    public void circles(List<modelCircle> circles) {
        keeper.circles(circles);
    }
}
