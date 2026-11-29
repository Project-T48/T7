package com.projectt48.T7.internal.chat;

import com.projectt48.T6.enums.enumWs;
import com.projectt48.T6.model.modelMessageGroup;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import com.projectt48.T7.chat.MessageChange;
import com.projectt48.T7.chat.MessageList;

/**
 * Les lignes et les listes que fabriquent les tests de {@link MessageList}.
 *
 * <p>T8 {@code MessageRows} before phase 2 of HiF T8-VERS-T7.md.
 */
final class MessageRows {

    private MessageRows() {
    }

    static modelMessageGroup message(String idMessage, String idUser, enumWs tag) {
        final modelMessageGroup message = new modelMessageGroup();
        message.setIdMessage(idMessage);
        message.setIdUser(idUser);
        message.setTagMessage(tag);
        return message;
    }

    /**
     * Un vrai message.
     */
    static modelMessageGroup text(String idMessage, String idUser) {
        return message(idMessage, idUser, enumWs.notificationMessageWs);
    }

    /**
     * L'annonce « il écrit ».
     */
    static modelMessageGroup typing(String idMessage, String idUser) {
        return message(idMessage, idUser, enumWs.presCallMessageWs);
    }

    /**
     * La fin de saisie.
     */
    static modelMessageGroup stopped(String idMessage, String idUser) {
        return message(idMessage, idUser, enumWs.removePresCallMessageWs);
    }

    static List<modelMessageGroup> list(modelMessageGroup... rows) {
        return new ArrayList<>(Arrays.asList(rows));
    }

    static List<MessageChange> changes(MessageChange... changes) {
        return Arrays.asList(changes);
    }

    static MessageChange inserted(int position, int count) {
        return new MessageChange(MessageChange.Kind.INSERTED, position, count);
    }

    static MessageChange inserted(int position) {
        return new MessageChange(MessageChange.Kind.INSERTED, position, 1);
    }

    static MessageChange removed(int position) {
        return new MessageChange(MessageChange.Kind.REMOVED, position, 1);
    }

    static MessageChange changed(int position) {
        return new MessageChange(MessageChange.Kind.CHANGED, position, 1);
    }

    static MessageChange refreshed(int position) {
        return new MessageChange(MessageChange.Kind.REFRESHED, position, 1);
    }

    static MessageChange waitRowRemoved(int position) {
        return new MessageChange(MessageChange.Kind.WAIT_ROW_REMOVED, position, 1);
    }

    /**
     * Les identifiants des lignes, {@code null} pour la ligne d'attente.
     */
    static List<String> ids(List<modelMessageGroup> list) {
        final List<String> ids = new ArrayList<>();
        for (modelMessageGroup row : list) ids.add(row == null ? null : row.getIdMessage());
        return ids;
    }
}
