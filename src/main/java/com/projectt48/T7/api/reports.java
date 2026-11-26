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
 * Les signalements.
 *
 * <p>Le serveur en tire des conséquences automatiques : un signalement vaut vingt-quatre heures
 * d'exclusion, deux en valent soixante-douze, trois une semaine, quatre une exclusion définitive.
 * L'application n'a pas à recopier ce barème — elle signale, le serveur décide, et le flux temps
 * réel notifie l'utilisateur concerné.
 */
public final class reports {

    private final transport transport;

    reports(transport transport) {
        this.transport = transport;
    }

    /**
     * Signale un utilisateur, un groupe ou un message.
     *
     * @param idReport      identifiant de l'élément visé — utilisateur, groupe ou message selon le motif
     * @param idUserVise    l'utilisateur mis en cause
     * @param idUserAuteur  l'auteur du signalement
     * @param motif         ce qui est reproché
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
        // divided by the weight of the reporter's circle, and the reporter had not enough spendable points)
        final String code = reader.text(response.data(), "Code_Return", "reussite");
        return result.success(code != null ? code : "ok");
    }

    /**
     * L'état des signalements visant un utilisateur — combien, et jusqu'à quand il est exclu.
     */
    public result<modelReportedUser> status(String idUser) {
        final serverResponse response = transport.call("selectSingleReportedWs", Map.of("idUser", idUser));
        if (!response.successful()) return result.failure(response.reason());

        final modelReportedUser status =
                reader.first(response.data(), "UserReported", modelReportedUser.class);
        return status != null ? result.success(status) : result.failure(serverResponse.REASON_UNREADABLE);
    }

    /**
     * Tous les utilisateurs signalés — ce qu'une modération consulte, pas un écran ordinaire.
     */
    public result<List<modelReportedUser>> all() {
        final serverResponse response = transport.call("selectAllReportedWs", Map.of());
        if (!response.successful()) return result.failure(response.reason());
        return result.success(reader.list(response.data(), "UsersReported", modelReportedUser.class));
    }
}
