/*
 *
 */
package com.projectt48.T7.api;

import com.projectt48.T6.enums.enumAlertType;
import com.projectt48.T6.model.modelAlert;
import com.projectt48.T7.internal.net.reader;
import com.projectt48.T7.internal.net.transport;
import com.projectt48.T7.records.missedAlerts;
import com.projectt48.T7.records.result;
import com.projectt48.T7.records.serverResponse;

import java.util.List;
import java.util.Map;

/**
 * The alerts a session missed (owner of HiF, 2026-11-16): HiF sends an alert to the open sessions only, and keeps the
 * ones a person reads (events, maintenance) for the days its administration chose. The host asks at each connection
 * for those sent after the last it holds.
 */
public final class alertHistory {

    /** The days HiF keeps the alerts when its answer does not say (its own default). */
    public static final int DEFAULT_KEEP_DAYS = 30;

    private final transport transport;

    alertHistory(transport transport) {
        this.transport = transport;
    }

    /**
     * The alerts sent after {@code after} (ms; 0 for all those kept), oldest first, 200 at most (the most recent).
     * Failure reasons: those of the transport, {@code unknown} (no session of an account), {@code sql}.
     */
    public result<missedAlerts> missed(long after) {
        return read(transport.call("selectAlerts", Map.of("after", String.valueOf(Math.max(0, after)))));
    }

    /**
     * Likewise, of one kind only (HiF beta-55): a page of the host's Alerts section whose switch comes back on takes
     * back what was kept meanwhile. Failure reasons: those of {@link #missed(long)}, and {@code var} for a kind HiF
     * does not keep.
     */
    public result<missedAlerts> missed(long after, enumAlertType kind) {
        if (kind == null) return missed(after);
        return read(transport.call("selectAlerts",
                Map.of("after", String.valueOf(Math.max(0, after)), "kind", kind.name())));
    }

    private static result<missedAlerts> read(serverResponse response) {
        if (!response.successful()) return result.failure(response.reason());
        final List<modelAlert> alerts = reader.list(response.data(), "Alerts", modelAlert.class);
        final int keepDays = reader.integer(response.data(), "Retention", "keepDays", DEFAULT_KEEP_DAYS);
        return result.success(new missedAlerts(alerts, keepDays > 0 ? keepDays : DEFAULT_KEEP_DAYS));
    }
}
