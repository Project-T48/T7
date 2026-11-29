package com.projectt48.T7.internal.account;

import com.google.gson.reflect.TypeToken;
import com.projectt48.T6.model.modelCircle;
import com.projectt48.T6.model.modelCircleRights;
import com.projectt48.T7.account.AccountState;
import com.projectt48.T7.host.Journal;
import com.projectt48.T7.host.Store;
import com.projectt48.T7.internal.host.Stored;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Supplier;

/**
 * The account's values in the host's {@link Store} (HiF T8-VERS-T7.md, phase 8): T8 kept them in its preferences
 * ({@code fonctionUserPreferences.getCircleRights}, {@code getPoints}, {@code getCircleAll}) until then.
 *
 * <p>A value that cannot be read counts as absent ({@link Stored}): no rights, {@code 0} points, no circle — what the
 * host showed before the first reading.
 */
final class StoredAccount implements AccountLedger.Keeper {

    private final Supplier<@Nullable String> account;
    private final Stored<modelCircleRights> rights;
    private final Stored<Double> points;
    private final Stored<List<modelCircle>> circles;

    StoredAccount(Store store, Supplier<@Nullable String> account, Journal journal) {
        this.account = account;
        this.rights = Stored.of(store, AccountState.RIGHTS_KEY, modelCircleRights.class, journal);
        this.points = Stored.of(store, AccountState.POINTS_KEY, Double.class, journal);
        this.circles = Stored.of(store, AccountState.CIRCLES_KEY, new TypeToken<List<modelCircle>>() {
        }.getType(), journal);
    }

    @Override
    public @Nullable String account() {
        return account.get();
    }

    @Override
    public @Nullable modelCircleRights rights() {
        return rights.load();
    }

    @Override
    public void rights(modelCircleRights rights) {
        this.rights.save(rights);
    }

    @Override
    public double points() {
        final @Nullable Double kept = points.load();
        return kept != null ? kept : 0;
    }

    @Override
    public void points(double points) {
        this.points.save(points);
    }

    @Override
    public List<modelCircle> circles() {
        final @Nullable List<modelCircle> kept = circles.load();
        if (kept == null) return Collections.emptyList();
        // a list written by hand may hold a null: the catalogue never shows one
        final List<modelCircle> known = new ArrayList<>(kept);
        known.removeIf(circle -> circle == null);
        return Collections.unmodifiableList(known);
    }

    @Override
    public void circles(List<modelCircle> circles) {
        this.circles.save(new ArrayList<>(circles));
    }
}
