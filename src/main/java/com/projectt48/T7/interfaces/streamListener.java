/*
 *
 */
package com.projectt48.T7.interfaces;

import com.projectt48.T6.model.modelAlert;
import com.projectt48.T6.enums.enumWs;
import com.projectt48.T6.model.modelDeletedWs;
import com.projectt48.T6.model.modelGroup;
import com.projectt48.T6.model.modelInfoWs;
import com.projectt48.T6.model.modelKeyPrivateUser;
import com.projectt48.T6.model.modelMessageWs;
import com.projectt48.T6.model.modelRegisteredGroupsWs;
import com.projectt48.T6.model.modelRemovedUserForGroupWs;
import com.projectt48.T6.model.modelReportedWsResponse;
import com.projectt48.T6.model.modelRequestGroupUserWs;
import com.projectt48.T6.model.modelUserUpdate;
import com.projectt48.T6.model.modelUserWs;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * Ce que l'application veut savoir du flux temps réel.
 *
 * <p>Toutes les méthodes ont un corps vide : une application n'implémente que les événements qui la
 * concernent. Un écran de conversation n'écoute que les messages ; un service de notification
 * n'écoute que ce qui arrive quand l'application est en arrière-plan.
 *
 * <p><strong>Ces méthodes sont appelées depuis le thread du transport</strong>, jamais depuis celui
 * de l'interface. C'est délibéré : T7 ne connaît pas la notion de « thread d'affichage », qui
 * n'existe ni de la même façon ni sous le même nom selon l'hôte. À l'application de rebasculer où
 * il faut — {@code runOnUiThread} sur Android, {@code UI.access} sous Vaadin.
 */
public interface streamListener {

    /** La connexion est établie et le serveur a répondu. */
    default void onOpen() {
    }

    /**
     * HiF greeted a numbered connection (the resume, HiF 2.0.0-beta-36), before any other frame of it.
     *
     * <p>{@code resumed} true: the stream goes on from where the last connection stopped — the frames missed during
     * the cut follow, and what this side sent without an answer was sent again; there is nothing to read again.
     * False: a new stream (a first connection, or a cut too long or too busy for HiF to keep what was missed): the
     * application reads again what it shows, as after any loss. Also called with false, exceptionally, when frames
     * turn out to be missing in a numbered stream. A HiF without the resume never calls it.
     */
    default void onResume(boolean resumed) {
    }

    /**
     * La clé privée de session, premier message envoyé par le serveur après l'ouverture. Elle
     * porte les clés fonctionnelles qui autorisent les envois suivants.
     */
    default void onPrivateKey(modelKeyPrivateUser key) {
    }

    /**
     * Un message est arrivé dans un groupe.
     *
     * <p>Six drapeaux aboutissent ici — un message ordinaire, sa modification, un point ajouté ou
     * retiré, un appel en cours ou terminé. Le drapeau est donné parce qu'il change ce que
     * l'application en fait, et parce qu'il n'est retrouvable nulle part dans la charge.
     */
    default void onMessage(enumWs flag, modelMessageWs message) {
    }

    /** Un groupe a été créé. */
    default void onNewGroup(modelGroup groupe) {
    }

    /** Les groupes et leurs clés, après une demande d'inscription. */
    default void onRegisteredGroups(modelRegisteredGroupsWs groups) {
    }

    /**
     * Un utilisateur s'est retiré de groupes, ou en a été retiré — déconnexion ordinaire, chute de
     * connexion, ou retrait explicite. Les trois arrivent ici.
     */
    default void onUserRemoved(modelRemovedUserForGroupWs retrait) {
    }

    /**
     * Des profils publics viennent d'être transmis, en réponse à une demande d'inscription.
     *
     * <p>Ce message est le seul dont la charge voyage dans l'entête plutôt qu'à côté : le serveur
     * la range dans {@code usersWs}. T7 la sort de là pour que l'application n'ait pas à connaître
     * cette exception.
     */
    default void onRegisteredUsers(List<modelUserWs> users) {
    }

    /** Un signalement concerne l'utilisateur connecté. */
    default void onReport(modelReportedWsResponse signalement) {
    }

    /** Un profil a changé. */
    default void onUserUpdate(modelUserUpdate miseAJour) {
    }

    /** Une demande d'action sur un groupe privé — invitation, bannissement. */
    default void onPrivateGroupAction(modelRequestGroupUserWs demande) {
    }

    /**
     * A message was deleted by its author (the {@code deleteMessage} route), possibly from another of
     * this account's devices.
     *
     * <p>The application drops the message from its memory and from the screen of that group; there is
     * nothing to show in its place. The event carries identifiers and the moment of the deletion, never
     * the content. A member who was not connected when it was sent does not receive it: the message is
     * absent after the next reload. The files of the message now answer 404.
     */
    default void onMessageDeleted(modelDeletedWs deleted) {
    }

    /**
     * A group was deleted by its creator (the {@code deleteGroup} route), possibly from another of
     * this account's devices. {@code deleted.getIdMessage()} is {@code null}.
     *
     * <p>The application drops the group and everything it holds (messages, keys, counters) and leaves
     * its screen if it is open. Same delivery rules as {@link #onMessageDeleted}.
     */
    default void onGroupDeleted(modelDeletedWs deleted) {
    }

    /**
     * Un événement dont T7 n'a pas de forme typée, ou qu'il n'a pas su lire.
     *
     * <p>Rien n'est perdu en silence : l'entête et la charge brute sont remontées telles quelles,
     * pour que l'application puisse tracer ce qu'elle a reçu plutôt que de découvrir un trou.
     *
     * <p>{@code flag} est {@code null} quand le serveur a envoyé un drapeau que cette version ne
     * connaît pas (un événement plus récent que T6) : ce n'est pas une erreur, le flux continue.
     */
    default void onUnknownEvent(enumWs flag, modelInfoWs header, @Nullable String payload) {
    }

    /**
     * Une alerte du canal des alertes, telle qu'elle est arrivée : sa signature n'est pas encore vérifiée. L'application
     * la vérifie avec la clé de son type ({@code alerts.verified}) avant d'agir.
     */
    default void onAlert(modelAlert alert) {
    }

    /** La connexion s'est fermée. */
    default void onClose(int code, String reason) {
    }

    /** Une erreur de transport, ou une charge illisible. */
    default void onError(Throwable cause) {
    }

    /**
     * Le flux ne peut pas s'ouvrir parce que la session est perdue pour de bon : le serveur l'a refusée et le
     * jeton de renouvellement manquait ou a été refusé. Il n'y a rien à retenter — l'utilisateur doit se
     * reconnecter. (Une session refusée que T7 a pu rouvrir arrive, elle, par {@link #onError} : la tentative
     * suivante passera avec la nouvelle session.)
     */
    default void onSessionLost() {
    }
}
