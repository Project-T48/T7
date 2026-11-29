package com.projectt48.T7.internal.chat;

import com.projectt48.T6.enums.enumWs;
import com.projectt48.T6.model.modelMessageGroup;
import com.projectt48.T6.model.modelUpdateMessage;
import com.projectt48.T7.chat.Drafts;
import com.projectt48.T7.chat.MurmurBoard;
import com.projectt48.T7.chat.MurmurFrames;
import com.projectt48.T7.chat.TempleKey;
import com.projectt48.T7.host.Clock;
import com.projectt48.T7.host.Journal;
import com.projectt48.T7.internal.host.Journals;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;

/** The {@link MurmurFrames}, and the form of a typing frame on the wire. */
public final class MurmurWire implements MurmurFrames {

    private final MurmurBoard board;
    private final Drafts drafts;
    private final Clock clock;
    private final Journal journal;

    public MurmurWire(MurmurBoard board, Drafts drafts, Clock clock, Journal journal) {
        this.board = board;
        this.drafts = drafts;
        this.clock = clock;
        this.journal = journal;
    }

    @Override
    public boolean received(String server, @Nullable String ownId, enumWs flag, modelMessageGroup frame) {
        final String idGroup = frame.getIdGroup();
        final String idUser = frame.getIdUser();
        if (idGroup == null || idGroup.isEmpty() || idUser == null || idUser.isEmpty()) return false;
        final long now = clock.now();
        final boolean own = idUser.equals(ownId);
        if (own) {
            final String draft = draftOf(frame);
            if (draft != null) drafts.remote(TempleKey.of(server, idGroup), draft, now);
        }
        if (flag == enumWs.presCallMessageWs) {
            final boolean began = board.heard(server, idGroup, idUser, now);
            if (began) trace("il écrit : " + who(own, idUser) + ", groupe " + idGroup);
            return began && !own;
        }
        if (flag == enumWs.removePresCallMessageWs) {
            board.ended(server, idGroup, idUser);
            trace("fin de saisie : " + who(own, idUser) + ", groupe " + idGroup);
        }
        return false;
    }

    @Override
    public void message(String server, @Nullable String ownId, modelMessageGroup message) {
        final String idGroup = message.getIdGroup();
        final String idUser = message.getIdUser();
        if (idGroup == null || idGroup.isEmpty() || idUser == null || idUser.isEmpty()) return;
        board.ended(server, idGroup, idUser);
        if (idUser.equals(ownId) && !drafts.wasSentHere(message.getIdMessage())) {
            drafts.remote(TempleKey.of(server, idGroup), "", clock.now());
        }
    }

    /** The announcement of a field, as the stream relays it (see {@link com.projectt48.T7.chat.Murmur#announcement}). */
    public static modelMessageGroup announcement(String idGroup, String idUser, long date, String key,
                                                 @Nullable String draft) {
        final modelMessageGroup message = new modelMessageGroup();
        message.setIdGroup(idGroup);
        message.setIdMessage(idGroup);
        message.setIdUser(idUser);
        message.setDate(date);
        message.setMessage(null);
        message.setKeyMessage(key);
        message.setUpdates(carrying(draft, idUser, date));
        return message;
    }

    /** The draft a typing frame carries: its single update's text; {@code null} when it carries none. */
    static @Nullable String draftOf(modelMessageGroup frame) {
        final ArrayList<modelUpdateMessage> updates = frame.getUpdates();
        if (updates == null || updates.size() != 1 || updates.get(0) == null) return null;
        final String text = updates.get(0).getNewMessage();
        return text != null ? text : "";
    }

    /** The draft as a typing frame carries it: one update with the text, or none when the drafts are not shared. */
    static ArrayList<modelUpdateMessage> carrying(@Nullable String draft, @Nullable String idUser, long date) {
        final ArrayList<modelUpdateMessage> updates = new ArrayList<>();
        if (draft == null) return updates;
        final modelUpdateMessage update = new modelUpdateMessage();
        update.setIdUser(idUser != null ? idUser : "");
        update.setNewMessage(draft);
        update.setDate(date);
        updates.add(update);
        return updates;
    }

    private static String who(boolean own, String idUser) {
        return own ? "vous, sur un autre appareil" : "auteur " + idUser;
    }

    private void trace(String line) {
        Journals.info(journal, TAG, "réception : " + line);
    }
}
