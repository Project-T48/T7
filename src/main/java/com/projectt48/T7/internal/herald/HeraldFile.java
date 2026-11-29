package com.projectt48.T7.internal.herald;

import com.projectt48.T7.chat.TempleKey;
import com.projectt48.T7.herald.HeraldAlert;
import com.projectt48.T7.herald.HeraldInbox;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The inbox as the store keeps it: the fields of T8's {@code AlertInbox.Content} before phase 2, name for name. The
 * alerts, the days HiF keeps them (its last answer), the time of the most recent alert ever filed (a cleared page does
 * not lower it, so HiF does not give its alerts again), and for each cleared page the time of the last alert it held
 * (a page that takes back its history never brings back what was cleared). Plain fields for Gson.
 */
public final class HeraldFile {

    private int keepDays;
    private long latestFiled;
    private @Nullable HashMap<String, Long> clearedUpTo;
    private @Nullable ArrayList<HeraldEntry> alerts;

    /** For Gson. */
    @SuppressWarnings("unused")
    private HeraldFile() {
    }

    HeraldFile(int keepDays, long latestFiled, Map<String, Long> clearedUpTo, List<HeraldAlert> alerts) {
        this.keepDays = keepDays;
        this.latestFiled = latestFiled;
        this.clearedUpTo = clearedUpTo.isEmpty() ? null : new HashMap<>(clearedUpTo);
        final ArrayList<HeraldEntry> entries = new ArrayList<>();
        for (HeraldAlert alert : alerts) entries.add(HeraldEntry.of(alert));
        this.alerts = entries;
    }

    /** The time of the last alert each cleared page held. */
    Map<String, Long> clearedUpTo() {
        final HashMap<String, Long> cleared = clearedUpTo;
        return cleared == null ? new HashMap<>() : new HashMap<>(cleared);
    }

    /** The most recent alert of the Sanctuary ever filed: the alerts of the other Temples never move it. */
    long latestFiled() {
        long latest = latestFiled;
        for (HeraldAlert alert : alerts()) if (alert.server() == null) latest = Math.max(latest, alert.at());
        return latest;
    }

    /** The most recent alert of the Temple at {@code server} the inbox holds; 0 without one. */
    long latestFiledOf(String server) {
        final String id = TempleKey.server(server);
        long latest = 0;
        for (HeraldAlert alert : alerts()) if (id.equals(alert.server())) latest = Math.max(latest, alert.at());
        return latest;
    }

    int keepDays() {
        return keepDays > 0 ? keepDays : HeraldInbox.DEFAULT_KEEP_DAYS;
    }

    /** The complete alerts: a file written by another version may lack a field, such an entry is left out. */
    List<HeraldAlert> alerts() {
        final List<HeraldAlert> complete = new ArrayList<>();
        final ArrayList<HeraldEntry> entries = alerts;
        if (entries == null) return complete;
        for (HeraldEntry entry : entries) {
            final HeraldAlert alert = entry == null ? null : entry.alert();
            if (alert != null) complete.add(alert);
        }
        return complete;
    }
}
