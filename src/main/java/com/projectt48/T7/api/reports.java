/*
 *
 */
package com.projectt48.T7.api;

import com.projectt48.T6.enums.enumRefReport;
import com.projectt48.T6.model.modelReportedUser;
import com.projectt48.T7.internal.net.reader;
import com.projectt48.T7.internal.net.transport;
import com.projectt48.T7.records.serverResponse;
import com.projectt48.T7.records.result;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The reports.
 *
 * <p>The server draws the consequences from them: enough of them in a day make the account fall, each fall leads to a
 * tier, the last one is the 13th circle (HiF UNDERGROUND.md §6.2). The application does not have to copy this scale —
 * it reports, the server decides, and the real-time stream notifies the user concerned.
 */
public final class reports {

    /**
     * {@link #report}: the account reported is in a tier, HiF refuses every report about it, its groups and its media
     * until the tier ends (HiF 2.0.0-beta-143).
     */
    public static final String INTERRUPTED = "interrupted";

    private final transport transport;

    reports(transport transport) {
        this.transport = transport;
    }

    /**
     * Reports a user, a group or a message.
     *
     * @param idReport      identifier of the element targeted — user, group or message depending on the reason
     * @param idUserVise    the user called into question
     * @param idUserAuteur  the author of the report
     * @param motif         what is complained of
     */
    public result<String> report(String idReport, String idUserTarget, String idUserAuthor,
                                     enumRefReport reason, long date) {
        final Map<String, String> parameters = new LinkedHashMap<>();
        parameters.put("idReport", idReport);
        parameters.put("idUserReport", idUserTarget);
        parameters.put("idUserRequest", idUserAuthor);
        parameters.put("nameOfReport", reason.name());
        parameters.put("date", String.valueOf(date));

        final serverResponse response = transport.call("insertReport", parameters);
        if (!response.successful()) return result.failure(response.reason());

        // "true", "userDate", "reportExist", or "points" (HiF 2.0.0-beta-19: a report costs the penalty of its kind
        // divided by the weight of the reporter's circle, and the reporter had not enough spendable points), or
        // INTERRUPTED
        final String code = reader.text(response.data(), "Code_Return", "reussite");
        return result.success(code != null ? code : "ok");
    }

    /**
     * Where the reports put a user: the tier of their last fall, and when it ends.
     */
    public result<modelReportedUser> status(String idUser) {
        final serverResponse response = transport.call("selectSingleReportedWs", Map.of("idUser", idUser));
        if (!response.successful()) return result.failure(response.reason());

        final modelReportedUser status =
                reader.first(response.data(), "UserReported", modelReportedUser.class);
        return status != null ? result.success(status) : result.failure(serverResponse.REASON_UNREADABLE);
    }

    /**
     * All the reported users — what moderation consults, not an ordinary screen.
     */
    public result<List<modelReportedUser>> all() {
        final serverResponse response = transport.call("selectAllReportedWs", Map.of());
        if (!response.successful()) return result.failure(response.reason());
        return result.success(reader.list(response.data(), "UsersReported", modelReportedUser.class));
    }
}
