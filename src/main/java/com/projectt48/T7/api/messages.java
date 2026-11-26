/*
 *
 */
package com.projectt48.T7.api;

import com.projectt48.T6.enums.enumRefReturnDelete;
import com.projectt48.T6.model.modelMessageGroup;
import com.projectt48.T7.internal.net.reader;
import com.projectt48.T7.internal.net.transport;
import com.projectt48.T7.records.serverResponse;
import com.projectt48.T7.records.result;
import org.jspecify.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Les messages : les envoyer, les modifier, les relire, les noter.
 *
 * <h2>Écrire n'est pas diffuser</h2>
 * Ces appels <strong>enregistrent</strong> un message ; ils ne le diffusent pas. La diffusion aux
 * autres membres passe par le flux temps réel — {@code stream().send(...)} avec la clé
 * fonctionnelle correspondante. Un message enregistré sans être annoncé n'apparaîtra chez les
 * autres qu'à leur prochaine relecture du groupe.
 */
public final class messages {

    private final transport transport;

    messages(transport transport) {
        this.transport = transport;
    }

    /**
     * The reason {@link #send} fails with when the group forbids text (HiF APRES-TESTS.md §3): only a media alone,
     * without a caption, may be posted there.
     */
    public static final String REASON_FORBIDDEN_TEXT = "forbidden_text";

    /** The reason {@link #send} fails with when the text holds a link and the group forbids links. */
    public static final String REASON_FORBIDDEN_LINK = "forbidden_link";

    /**
     * Enregistre un message dans un groupe.
     *
     * @param idMessage    identifiant choisi par le client
     * @param mediaContent vrai si le message porte des médias, enregistrés séparément par
     *                     {@link #attachMedia}
     */
    public result<String> send(String idGroup, String idUser, String idMessage,
                                    String message, boolean mediaContent, long date) {
        final Map<String, String> parameters = new LinkedHashMap<>();
        parameters.put("idGroup", idGroup);
        parameters.put("idUser", idUser);
        parameters.put("idMessage", idMessage);
        parameters.put("message", message);
        // le serveur lit un entier, pas un booléen : "true" y lèverait une NumberFormatException
        parameters.put("mediaContent", mediaContent ? "1" : "0");
        parameters.put("date", String.valueOf(date));

        return returnCode(transport.call("insertMessage", parameters));
    }

    /**
     * Modifie un message déjà envoyé. Le serveur conserve l'historique : une modification s'ajoute,
     * elle ne remplace pas.
     */
    public result<String> update(String idGroup, String idMessage, String newMessage, long date) {
        final Map<String, String> parameters = new LinkedHashMap<>();
        parameters.put("idGroup", idGroup);
        parameters.put("idMessage", idMessage);
        parameters.put("newMessage", newMessage);
        parameters.put("date", String.valueOf(date));

        return returnCode(transport.call("updateMessage", parameters));
    }

    /**
     * Deletes a message of the caller, and the files its media stored on the server.
     *
     * <p>HiF takes the author from the session: only the author can delete a message, and the
     * caller never names a user. The message record, its edit history and its media rows are removed,
     * then the folder {@code RessourceUser/<author>/ressources_Group_<idGroup>/media_message_<idMessage>/}
     * is purged. Votes already given are kept: points once earned are not taken back.
     *
     * <p>Like everything that writes, this does not tell the other members. They keep the message on
     * screen until they reload the group, and a read of one of its media then answers 404
     * (see {@code resources.classify}). A client that wants the others to drop it at once has to say so
     * on the real-time stream; HiF has no such announcement for a deletion.
     *
     * @return {@link enumRefReturnDelete#ok} when it was deleted, {@link enumRefReturnDelete#notFound}
     *         when there was nothing to delete for this caller (no such message, or not theirs: the
     *         server does not say which); a failure for a missing session, a refused or unreachable
     *         call (reason {@code http-429}: too many deletions, retry later)
     */
    public result<enumRefReturnDelete> delete(String idGroup, String idMessage) {
        final Map<String, String> parameters = new LinkedHashMap<>();
        parameters.put("idGroup", idGroup);
        parameters.put("idMessage", idMessage);

        return deleteCode(transport.call("deleteMessage", parameters));
    }

    /**
     * Vote pour un message. Un vote est définitif et ne compte qu'une fois : le serveur répond
     * {@code ok} s'il l'enregistre, {@code exist} si ce compte avait déjà voté, {@code author} pour
     * son propre message. Seul {@code ok} s'annonce aux autres membres. A vote costs the voter 1 point divided by the
     * weight of their circle (HiF 2.0.0-beta-19): without enough spendable points it is a failure {@code points}.
     *
     * @param idUserRequest l'auteur du point, distinct de l'auteur du message
     */
    public result<String> togglePoint(String idGroup, String idMessage, String idUserAuthor, String idUserRequest) {
        final Map<String, String> parameters = new LinkedHashMap<>();
        parameters.put("idGroup", idGroup);
        parameters.put("idMessage", idMessage);
        parameters.put("idUser", idUserAuthor);
        parameters.put("idUserRequest", idUserRequest);

        return returnCode(transport.call("insertActionMessage", parameters));
    }

    /**
     * Rattache un média à un message. Le média lui-même est déposé ailleurs : cet appel n'enregistre
     * que sa description et son adresse.
     */
    public result<String> attachMedia(String idMessage, String idMedia, String idUser, String name,
                                         String description, String extension, String url, long size, long date) {
        final Map<String, String> parameters = new LinkedHashMap<>();
        parameters.put("idMessage", idMessage);
        parameters.put("idMedia", idMedia);
        parameters.put("idUser", idUser);
        parameters.put("name", name);
        parameters.put("descriptif", description);
        parameters.put("extension", extension);
        parameters.put("url", url);
        parameters.put("size", String.valueOf(size));
        parameters.put("date", String.valueOf(date));

        return returnCode(transport.call("insertMediaGroup", parameters));
    }

    /**
     * Les messages d'un groupe.
     */
    public result<List<modelMessageGroup>> ofGroup(String idGroup) {
        final serverResponse response = transport.call("selectMessageOneGroup", Map.of("idGroup", idGroup));
        if (!response.successful()) return result.failure(response.reason());

        // la réponse ne répète pas l'identifiant du groupe dans chaque message : il est connu de
        // l'appel, on le repose ici pour que le modèle soit complet
        final List<modelMessageGroup> messages = reader.list(response.data(), "MessageGroup", modelMessageGroup.class);
        for (modelMessageGroup message : messages) message.setIdGroup(idGroup);
        return result.success(messages);
    }

    /**
     * Les messages de plusieurs groupes en un appel — ce qu'utilise l'ouverture d'une session, pour
     * ne pas enchaîner un appel par groupe suivi.
     *
     * <p>Le serveur range les messages par groupe, sous des clés {@code GroupId<identifiant>} ;
     * l'identifiant est reposé dans chaque message pour que la liste rendue soit exploitable à plat.
     *
     * @param idGroups les identifiants des groupes voulus
     */
    public result<List<modelMessageGroup>> ofGroups(List<String> idGroups) {
        final serverResponse response = transport.call("selectMessageMultipleGroup",
                Map.of("idGroups", String.join(",", idGroups)));
        if (!response.successful()) return result.failure(response.reason());

        final List<modelMessageGroup> messages = new ArrayList<>();
        for (Map.Entry<String, List<modelMessageGroup>> entry
                : reader.grouped(response.data(), "MessageGroup", "GroupId", modelMessageGroup.class).entrySet()) {
            for (modelMessageGroup message : entry.getValue()) {
                message.setIdGroup(entry.getKey());
                messages.add(message);
            }
        }
        return result.success(messages);
    }

    /**
     * The answer of a deletion: the state says whether the call went through, {@code Code_Return}
     * what the server did. A code that is not one of {@link enumRefReturnDelete} is a newer server's
     * word, not a success to guess at.
     */
    static result<enumRefReturnDelete> deleteCode(serverResponse response) {
        if (!response.successful()) return result.failure(response.reason());
        final @Nullable String code = reader.text(response.data(), "Code_Return", "reussite");
        if (code == null) return result.failure(serverResponse.REASON_UNREADABLE);
        try {
            return result.success(enumRefReturnDelete.valueOf(code));
        } catch (IllegalArgumentException unknown) {
            return result.failure(serverResponse.REASON_UNREADABLE);
        }
    }

    /**
     * Les servlets d'écriture de messages ne rendent pas de code : leur verdict tient dans l'état
     * de la réponse, que {@code transport} a déjà lu. {@code ok} vaut donc pour succès.
     */
    private result<String> returnCode(serverResponse response) {
        if (!response.successful()) return result.failure(response.reason());
        final @Nullable String code = reader.text(response.data(), "Code_Return", "reussite");
        return result.success(code != null ? code : "ok");
    }
}
