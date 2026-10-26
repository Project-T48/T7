/*
 *
 */
package com.projectt48.T7.api;

import com.projectt48.T6.enums.enumRefUserUpdate;
import com.projectt48.T6.model.modelUserWs;
import com.projectt48.T7.part.reader;
import com.projectt48.T7.part.transport;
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

    public users(transport transport) {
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
     * Les points accumulés par un utilisateur.
     */
    public result<Integer> points(String idUser) {
        final serverResponse response = transport.call("selectUserPoints", Map.of("idUser", idUser));
        if (!response.successful()) return result.failure(response.reason());
        return result.success(reader.integer(response.data(), "PointsUser", "points", 0));
    }

    /**
     * Modifie un champ du profil.
     *
     * <p>Seuls quatre champs sont modifiables, et {@link enumRefUserUpdate} les énumère : le serveur
     * refuse tout autre nom. Passer par l'énumération plutôt que par une chaîne évite d'écrire un
     * appel qui sera rejeté à l'exécution.
     *
     * <p>La valeur part telle quelle. Pour {@link enumRefUserUpdate#photo} c'est le chemin, relatif au
     * serveur de ressources, d'un fichier <em>déjà déposé</em> par l'utilisateur lui-même, sous
     * {@code RessourceUser/<idUser>/} ; le serveur en vérifie la forme (pas de remontée
     * d'arborescence, pas d'adresse absolue, pas d'autre compte) et répond {@code valueRefused} s'il
     * la refuse. Le code rendu vaut {@code true} quand la modification est enregistrée.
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
