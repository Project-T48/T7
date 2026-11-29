package com.projectt48.T7.internal.herald;

import com.projectt48.T6.enums.enumAlertType;
import com.projectt48.T7.herald.HeraldAlert;
import com.projectt48.T7.herald.HeraldCatalogue;
import com.projectt48.T7.herald.HeraldInbox;
import com.projectt48.T7.host.Journal;
import com.projectt48.T7.host.Store;
import com.projectt48.T7.internal.host.Stored;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;

/** The {@link HeraldInbox}, kept in the host's store under {@link HeraldInbox#STORE_KEY}. */
public final class HeraldKeeper implements HeraldInbox {

    private final Stored<HeraldFile> stored;
    private final Executor worker;
    private final Executor main;
    private final Object lock = new Object();
    private final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<>();
    private volatile List<HeraldAlert> snapshot = Collections.emptyList();
    private volatile int keepDays = DEFAULT_KEEP_DAYS;

    public HeraldKeeper(Store store, Journal journal, Executor worker, Executor main) {
        this.stored = Stored.of(store, STORE_KEY, HeraldFile.class, journal);
        this.worker = worker;
        this.main = main;
    }

    @Override
    public void addListener(Listener listener) {
        listeners.addIfAbsent(listener);
    }

    @Override
    public void removeListener(Listener listener) {
        listeners.remove(listener);
    }

    @Override
    public void refresh() {
        worker.execute(() -> {
            synchronized (lock) {
                load();
            }
            changed();
        });
    }

    @Override
    public void add(HeraldAlert alert, long now) {
        worker.execute(() -> {
            synchronized (lock) {
                final HeraldFile content = load();
                final List<HeraldAlert> alerts = content.alerts();
                if (!file(alerts, alert, content.clearedUpTo())) return;
                final long latest = alert.server() == null ? Math.max(content.latestFiled(), alert.at())
                        : content.latestFiled();
                save(new HeraldFile(content.keepDays(), latest, content.clearedUpTo(),
                        kept(alerts, now, content.keepDays())));
            }
            changed();
        });
    }

    @Override
    public void since(Since then) {
        worker.execute(() -> {
            final long latest;
            synchronized (lock) {
                latest = load().latestFiled();
            }
            then.from(Math.max(0, latest - 1));
        });
    }

    @Override
    public void since(String server, Since then) {
        worker.execute(() -> {
            final long latest;
            synchronized (lock) {
                latest = load().latestFiledOf(server);
            }
            then.from(Math.max(0, latest - 1));
        });
    }

    @Override
    public void merge(List<HeraldAlert> missed, int keepDays, long now) {
        worker.execute(() -> {
            synchronized (lock) {
                final HeraldFile content = load();
                final List<HeraldAlert> alerts = content.alerts();
                final Map<String, Long> cleared = content.clearedUpTo();
                long latest = content.latestFiled();
                for (HeraldAlert alert : missed) {
                    if (file(alerts, alert, cleared) && alert.server() == null) latest = Math.max(latest, alert.at());
                }
                final int days = keepDays > 0 ? keepDays : DEFAULT_KEEP_DAYS;
                save(new HeraldFile(days, latest, cleared, kept(alerts, now, days)));
            }
            changed();
        });
    }

    @Override
    public void markRead(String type) {
        worker.execute(() -> {
            boolean changed = false;
            synchronized (lock) {
                final HeraldFile content = load();
                final List<HeraldAlert> alerts = content.alerts();
                for (int i = 0; i < alerts.size(); i++) {
                    final HeraldAlert alert = alerts.get(i);
                    if (alert.type().equals(type) && !alert.read()) {
                        // a new alert: the screen may still be reading the old one
                        alerts.set(i, new HeraldAlert(alert.id(), alert.type(), alert.at(), alert.body(), true,
                                alert.server()));
                        changed = true;
                    }
                }
                if (changed) {
                    save(new HeraldFile(content.keepDays(), content.latestFiled(), content.clearedUpTo(), alerts));
                }
            }
            if (changed) changed();
        });
    }

    @Override
    public void clear(String type) {
        worker.execute(() -> {
            synchronized (lock) {
                final HeraldFile content = load();
                final List<HeraldAlert> alerts = content.alerts();
                final long latest = content.latestFiled();
                final Map<String, Long> cleared = content.clearedUpTo();
                for (HeraldAlert alert : alerts) {
                    if (alert.type().equals(type)) cleared.merge(type, alert.at(), Math::max);
                }
                alerts.removeIf(alert -> alert.type().equals(type));
                save(new HeraldFile(content.keepDays(), latest, cleared, alerts));
            }
            changed();
        });
    }

    // ------------------------------------------------------------------ what the screen reads (no store access)

    @Override
    public List<enumAlertType> pages() {
        final Set<String> present = new HashSet<>();
        for (HeraldAlert alert : snapshot) present.add(alert.type());
        final List<enumAlertType> pages = new ArrayList<>();
        for (enumAlertType type : HeraldCatalogue.SHOWN) if (present.contains(type.name())) pages.add(type);
        return pages;
    }

    @Override
    public List<HeraldAlert> alerts(enumAlertType type) {
        final List<HeraldAlert> alerts = new ArrayList<>();
        for (HeraldAlert alert : snapshot) if (alert.type().equals(type.name())) alerts.add(alert);
        alerts.sort(Comparator.comparingLong(HeraldAlert::at).reversed());
        return alerts;
    }

    @Override
    public int keepDays() {
        return keepDays;
    }

    @Override
    public int unread() {
        int count = 0;
        for (HeraldAlert alert : snapshot) if (!alert.read()) count++;
        return count;
    }

    @Override
    public int unread(enumAlertType type) {
        int count = 0;
        for (HeraldAlert alert : snapshot) if (!alert.read() && alert.type().equals(type.name())) count++;
        return count;
    }

    // ------------------------------------------------------------------ inside

    /**
     * Adds the alert unless one with its id is there, its kind is not shown, or its page was cleared after it; returns
     * whether it was added.
     */
    private static boolean file(List<HeraldAlert> alerts, HeraldAlert alert, Map<String, Long> cleared) {
        if (!HeraldRules.shown(HeraldRules.kind(alert.type()))) return false;
        final Long clearedAt = cleared.get(alert.type());
        if (clearedAt != null && alert.at() <= clearedAt) return false;
        for (HeraldAlert filed : alerts) if (filed.id().equals(alert.id())) return false;
        alerts.add(alert);
        return true;
    }

    /** Leaves out what is older than the days kept, and the oldest beyond {@link #MAX_PER_KIND} of a kind. */
    static List<HeraldAlert> kept(List<HeraldAlert> alerts, long now, int keepDays) {
        final long limit = now - TimeUnit.DAYS.toMillis(keepDays);
        final List<HeraldAlert> sorted = new ArrayList<>(alerts);
        sorted.sort(Comparator.comparingLong(HeraldAlert::at).reversed());
        final Map<String, Integer> perKind = new HashMap<>();
        final List<HeraldAlert> kept = new ArrayList<>();
        for (HeraldAlert alert : sorted) {
            if (alert.at() <= limit) continue;
            final int count = perKind.merge(alert.type(), 1, Integer::sum);
            if (count <= MAX_PER_KIND) kept.add(alert);
        }
        Collections.reverse(kept);
        return kept;
    }

    private HeraldFile load() {
        final HeraldFile stored = this.stored.load();
        final HeraldFile content = stored != null ? stored : new HeraldFile(DEFAULT_KEEP_DAYS, 0, Map.of(), List.of());
        snapshot = Collections.unmodifiableList(content.alerts());
        keepDays = content.keepDays();
        return content;
    }

    private void save(HeraldFile content) {
        stored.save(content);
        snapshot = Collections.unmodifiableList(content.alerts());
        keepDays = content.keepDays();
    }

    private void changed() {
        main.execute(() -> {
            for (Listener listener : listeners) listener.onHeraldChanged();
        });
    }
}
