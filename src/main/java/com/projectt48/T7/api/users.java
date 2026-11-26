/*
 *
 */
package com.projectt48.T7.api;

import com.projectt48.T6.enums.enumRefUserUpdate;
import com.projectt48.T6.model.modelUserWs;
import com.projectt48.T7.internal.net.reader;
import com.projectt48.T7.internal.net.transport;
import com.projectt48.T7.records.serverResponse;
import com.projectt48.T7.records.result;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Les profils publics : les lire, et modifier le sien.
 *
 * <p>À ne pas confondre avec {@link accounts}, qui traite l'identité — email, mot de passe, session.
 * Ici il n'est question que de ce que les autres voient : nom affiché, signature, photo, points.
 * La séparation suit celle du serveur depuis la reprise des comptes par T10 : l'identité lui
 * appartient, le profil reste à l'application.
 */
public final class users {

    private final transport transport;

    users(transport transport) {
        this.transport = transport;
    }

    /**
     * Le profil public d'un utilisateur.
     *
     * @param complet vrai pour charger aussi ce qui coûte au serveur — compteurs de messages,
     *                cercles achetés. Faux suffit à afficher un nom et une photo.
     */
    public result<modelUserWs> profile(String idUser, boolean complete) {
        final Map<String, String> parameters = new LinkedHashMap<>();
        parameters.put("idUser", idUser);
        parameters.put("loadComplexValue", String.valueOf(complete));

        final serverResponse response = transport.call("selectUserMessageAndGroup", parameters);
        if (!response.successful()) return result.failure(response.reason());

        final modelUserWs profile = reader.first(response.data(), "User", modelUserWs.class);
        if (profile == null) return result.failure(serverResponse.REASON_UNREADABLE);

        // le profil ne répète pas l'identifiant demandé : on le repose
        profile.setIdUser(idUser);
        return result.success(profile);
    }

    /**
     * Plusieurs profils en un appel.
     *
     * @param idUsers les identifiants, séparés par des virgules côté serveur
     */
    public result<List<modelUserWs>> profiles(List<String> idUsers) {
        final serverResponse response = transport.call("selectArrayUserMessageAndGroup",
                Map.of("idUser", String.join(",", idUsers)));
        if (!response.successful()) return result.failure(response.reason());

        // le serveur range chaque profil sous une clé {@code User<identifiant>} ; on remet cet
        // identifiant dans le modèle, que la réponse ne porte pas autrement
        final List<modelUserWs> profiles = new ArrayList<>();
        for (Map.Entry<String, List<modelUserWs>> entry
                : reader.grouped(response.data(), "User", "User", modelUserWs.class).entrySet()) {
            for (modelUserWs profile : entry.getValue()) {
                profile.setIdUser(entry.getKey());
                profiles.add(profile);
            }
        }
        return result.success(profiles);
    }

    /**
     * L'adresse de la photo de profil, seule — pour les affichages qui n'ont pas besoin du reste.
     */
    public result<String> photo(String idUser) {
        final serverResponse response = transport.call("selectPhotoByIdUser", Map.of("idUser", idUser));
        if (!response.successful()) return result.failure(response.reason());

        final String url = reader.text(response.data(), "User", "img");
        return url != null ? result.success(url) : result.failure(serverResponse.REASON_UNREADABLE);
    }

    /**
     * @return vrai si le compte existe encore côté serveur
     */
    public result<Boolean> exists(String idUser) {
        final serverResponse response = transport.call("selectUserByIdExist", Map.of("idUser", idUser));
        if (!response.successful()) return result.failure(response.reason());
        return result.success(reader.bool(response.data(), "Exist", "userExist"));
    }

    /**
     * Les points d'un utilisateur, à deux décimales ; ils peuvent être négatifs (POINTS-V2.md §2).
     */
    public result<Double> points(String idUser) {
        final serverResponse response = transport.call("selectUserPoints", Map.of("idUser", idUser));
        if (!response.successful()) return result.failure(response.reason());
        return result.success(reader.decimal(response.data(), "PointsUser", "points", 0));
    }

    /** The answer of {@link #updateProfile} when the change is recorded. */
    public static final String UPDATE_ACCEPTED = "true";

    /**
     * The answer of {@link #updateProfile} when the photo is not an address of a file of the caller
     * (an absolute address, another account, a climb out of the folder...). Asking again gives the
     * same answer.
     */
    public static final String UPDATE_VALUE_REFUSED = "valueRefused";

    /**
     * The answer of {@link #updateProfile} when the photo address is well formed but nothing is stored
     * there: the file has to be uploaded first (see {@link resources}).
     */
    public static final String UPDATE_FILE_NOT_FOUND = "fileNotFound";

    /**
     * Changes one field of the profile.
     *
     * <p>Only the fields of {@link enumRefUserUpdate} can be changed; the server refuses any other
     * name, and the enumeration avoids writing a call that would be rejected at run time.
     *
     * <p>The value is sent as it is. For {@link enumRefUserUpdate#photo} it is <strong>the path
     * returned by the upload</strong> ({@code RessourceUser/<idUser>/...}, see
     * {@link resources#classifyUpload}) of a file the user has already uploaded to HiF's resource
     * server. The server checks its shape (no climb out of the folder, no absolute address, no other
     * account) and that the file is stored.
     *
     * <p>The value of a successful result is the code the server answers:
     * <ul>
     *   <li>{@link #UPDATE_ACCEPTED} ({@code "true"}): recorded;</li>
     *   <li>{@link #UPDATE_VALUE_REFUSED}: the photo address is not a file of the caller;</li>
     *   <li>{@link #UPDATE_FILE_NOT_FOUND}: well-formed address, but no file is stored there: upload
     *       first;</li>
     *   <li>{@code userNoExist}, {@code refNoExist}: unknown account, unknown field.</li>
     * </ul>
     * Only the first one is a change; the others are answers, not failures, so the result is still
     * {@link result#successful() successful}: compare the value.
     */
    public result<String> updateProfile(String idUser, enumRefUserUpdate field, String value) {
        final Map<String, String> parameters = new LinkedHashMap<>();
        parameters.put("idUser", idUser);
        parameters.put("ref", field.name());
        parameters.put("value", value);

        final serverResponse response = transport.call("updateUser", parameters);
        if (!response.successful()) return result.failure(response.reason());

        final String code = reader.text(response.data(), "Code_Return", "reussite");
        return result.success(code != null ? code : "ok");
    }
}
