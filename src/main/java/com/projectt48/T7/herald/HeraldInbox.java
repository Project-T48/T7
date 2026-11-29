package com.projectt48.T7.herald;

import com.projectt48.T6.enums.enumAlertType;
import com.projectt48.T7.host.Journal;
import com.projectt48.T7.host.Store;
import com.projectt48.T7.internal.herald.HeraldKeeper;

import java.util.List;
import java.util.concurrent.Executor;

/**
 * The inbox of the Herald (owner, 2026-11-16): the alerts received live and those HiF kept while no session was open,
 * one page per kind, kept the days HiF's administration chose.
 *
 * <p>Everything that reads or writes the store runs on {@code worker} (one thread); the screen counts from the last
 * reading (no store access) and the listeners are called on {@code main}.
 *
 * <p>T8 {@code AlertInbox} before phase 2 of HiF T8-VERS-T7.md.
 */
public interface HeraldInbox {

    /**
     * The key of the inbox in the host's {@link Store}: the alerts, the days HiF keeps them, the time of the most
     * recent alert ever filed, and for each cleared page the time of the last alert it held (JSON).
     */
    String STORE_KEY = "herald";

    /** The most alerts kept per kind (HiF gives 200 at most per answer). */
    int MAX_PER_KIND = 200;

    /** Until HiF has said (T7 {@code alertHistory.DEFAULT_KEEP_DAYS}). */
    int DEFAULT_KEEP_DAYS = 30;

    /** Receives the time to ask HiF from, on the worker. */
    @FunctionalInterface
    interface Since {
        void from(long after);
    }

    /** Called on {@code main} when the alerts or their read state change. */
    @FunctionalInterface
    interface Listener {
        void onHeraldChanged();
    }

    static HeraldInbox create(Store store, Journal journal, Executor worker, Executor main) {
        return new HeraldKeeper(store, journal, worker, main);
    }

    void addListener(Listener listener);

    void removeListener(Listener listener);

    /** Reads the store again (a screen opens). */
    void refresh();

    /** Files an alert received live (shown kinds only); an alert already filed (same id) is not filed twice. */
    void add(HeraldAlert alert, long now);

    /**
     * Gives the time to ask HiF's history of the Sanctuary from ({@code selectAlerts}): the most recent alert ever
     * filed, less one millisecond (two alerts may share it; the id keeps them from being filed twice). Read before the
     * stream's alerts can be filed, so none sent in between is skipped.
     */
    void since(Since then);

    /** The same for the history of the Temple at {@code server} (its stream just opened). */
    void since(String server, Since then);

    /**
     * Files the alerts HiF kept ({@code selectAlerts}, every kind at the opening of the stream, or one kind when its
     * page comes back on) and takes its days. Alerts older than the newest filed are welcome: a page taking back its
     * history files them in their place.
     */
    void merge(List<HeraldAlert> missed, int keepDays, long now);

    /** The person opened the page of this kind: its alerts are read. */
    void markRead(String type);

    /** Empties the page of this kind; the page goes until its next alert, and what it held never comes back. */
    void clear(String type);

    /** The kinds that have a page: shown kinds with at least one alert, in the catalogue's order. */
    List<enumAlertType> pages();

    /** The alerts of a kind, newest first. */
    List<HeraldAlert> alerts(enumAlertType type);

    /** The days HiF keeps the alerts, as it last said; the inbox keeps them as long. */
    int keepDays();

    /** The alerts not seen yet, every kind. */
    int unread();

    int unread(enumAlertType type);
}
