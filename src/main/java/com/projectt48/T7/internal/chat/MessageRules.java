package com.projectt48.T7.internal.chat;

import static com.projectt48.T6.enums.enumWs.presCallMessageWs;
import static com.projectt48.T6.enums.enumWs.removePresCallMessageWs;

import com.projectt48.T6.enums.enumWs;
import com.projectt48.T6.model.modelMessageGroup;
import com.projectt48.T7.chat.MessageChange;
import com.projectt48.T7.chat.MessageChange.Kind;
import com.projectt48.T7.chat.MessageList;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The rules behind {@link MessageList}. */
public final class MessageRules {

    private MessageRules() {
    }

    // ---- reading ----

    public static @Nullable modelMessageGroup itemAt(List<modelMessageGroup> list, int position) {
        synchronized (list) {
            return position >= 0 && position < list.size() ? list.get(position) : null;
        }
    }

    public static int indexOf(List<modelMessageGroup> list, @Nullable String idMessage) {
        if (idMessage == null) return -1;
        synchronized (list) {
            for (int i = 0; i < list.size(); i++) {
                // the waiting row of a reload is a null in the list
                final modelMessageGroup message = list.get(i);
                if (message != null && idMessage.equals(message.getIdMessage())) return i;
            }
        }
        return -1;
    }

    // ---- writing ----

    public static List<MessageChange> addAll(List<modelMessageGroup> list, List<modelMessageGroup> incoming,
                                             boolean reverseOrder) {
        final List<MessageChange> changes = new ArrayList<>();
        synchronized (list) {
            dropWaitRows(list, changes);

            final Set<String> known = new HashSet<>();
            for (modelMessageGroup message : list) {
                if (message != null && message.getIdMessage() != null) known.add(message.getIdMessage());
            }
            final List<modelMessageGroup> fresh = new ArrayList<>();
            for (modelMessageGroup message : incoming) {
                if (message == null) continue;
                if (message.getIdMessage() == null || known.add(message.getIdMessage())) fresh.add(message);
            }
            if (fresh.isEmpty()) return changes;
            // by date: the server gave its rows in no order, and a recent message could show among the old ones; the
            // sort is stable, at the same date the order received stays
            fresh.sort(Comparator.comparingLong(modelMessageGroup::getDate));

            // the whole range is announced: one insertion announced for N rows added left the screen N - 1 behind
            final int start = reverseOrder ? 0 : list.size();
            list.addAll(start, fresh);
            changes.add(new MessageChange(Kind.INSERTED, start, fresh.size()));
        }
        return changes;
    }

    public static List<MessageChange> resume(List<modelMessageGroup> list, List<modelMessageGroup> received) {
        final List<MessageChange> changes = new ArrayList<>();
        synchronized (list) {
            dropWaitRows(list, changes);

            final Map<String, Integer> positions = new HashMap<>();
            for (int i = 0; i < list.size(); i++) {
                final modelMessageGroup row = list.get(i);
                if (row != null && row.getIdMessage() != null) positions.putIfAbsent(row.getIdMessage(), i);
            }

            final List<modelMessageGroup> fresh = new ArrayList<>();
            final Set<String> seen = new HashSet<>();
            for (modelMessageGroup message : received) {
                if (message == null) continue;
                final String id = message.getIdMessage();
                if (id == null) {
                    fresh.add(message);
                    continue;
                }
                final Integer position = positions.get(id);
                if (position == null) {
                    if (seen.add(id)) fresh.add(message);
                } else if (refreshKnown(list.get(position), message)) {
                    changes.add(new MessageChange(Kind.REFRESHED, position, 1));
                }
            }

            if (!fresh.isEmpty()) {
                fresh.sort(Comparator.comparingLong(modelMessageGroup::getDate));
                final int start = list.size();
                list.addAll(fresh);
                changes.add(new MessageChange(Kind.INSERTED, start, fresh.size()));
            }
        }
        return changes;
    }

    /** Takes from the server's message what can only grow; true when the shown message changed. */
    private static boolean refreshKnown(modelMessageGroup shown, modelMessageGroup server) {
        boolean changed = false;
        if (server.getPoints() > shown.getPoints()) {
            shown.setPoints(server.getPoints());
            changed = true;
        }
        if (server.isUserVoted() && !shown.isUserVoted()) {
            shown.setUserVoted(true);
            changed = true;
        }
        final int known = shown.getUpdates() == null ? 0 : shown.getUpdates().size();
        final int latest = server.getUpdates() == null ? 0 : server.getUpdates().size();
        if (latest > known) {
            shown.setUpdates(new ArrayList<>(server.getUpdates()));
            changed = true;
        }
        return changed;
    }

    public static List<MessageChange> insert(List<modelMessageGroup> list, modelMessageGroup message,
                                             boolean reverseOrder) {
        final enumWs tag = message.getTagMessage();
        final List<MessageChange> changes = new ArrayList<>();
        if (tag == presCallMessageWs || tag == removePresCallMessageWs) return changes;
        synchronized (list) {
            // a message already shown does not come twice (the server's echo, a reconnection of the stream)
            if (isShown(list, message.getIdMessage())) return changes;
            append(list, message, reverseOrder, changes);
        }
        return changes;
    }

    public static List<MessageChange> removeMessage(List<modelMessageGroup> list, @Nullable String idMessage) {
        final List<MessageChange> changes = new ArrayList<>();
        if (idMessage == null) return changes;
        synchronized (list) {
            // from the end: each removal shifts the positions after it
            for (int i = list.size() - 1; i >= 0; i--) {
                final modelMessageGroup row = list.get(i);
                if (row != null && idMessage.equals(row.getIdMessage())) {
                    list.remove(i);
                    changes.add(new MessageChange(Kind.REMOVED, i, 1));
                }
            }
        }
        return changes;
    }

    public static List<MessageChange> markObsolete(List<modelMessageGroup> list, @Nullable String idMessage) {
        final List<MessageChange> changes = new ArrayList<>();
        if (idMessage == null) return changes;
        synchronized (list) {
            for (int i = 0; i < list.size(); i++) {
                final modelMessageGroup message = list.get(i);
                if (message != null && idMessage.equals(message.getIdMessage()) && !message.isObsolete()) {
                    message.setObsolete(true);
                    changes.add(new MessageChange(Kind.CHANGED, i, 1));
                    break;
                }
            }
        }
        return changes;
    }

    public static List<MessageChange> addWaitRow(List<modelMessageGroup> list) {
        synchronized (list) {
            if (!list.isEmpty() && list.get(0) == null) return Collections.emptyList();
            list.add(0, null);
            return Collections.singletonList(new MessageChange(Kind.INSERTED, 0, 1));
        }
    }

    public static List<MessageChange> removeWaitRow(List<modelMessageGroup> list) {
        final List<MessageChange> changes = new ArrayList<>();
        synchronized (list) {
            dropWaitRows(list, changes);
        }
        return changes;
    }

    // ---- helpers ----

    private static boolean isShown(List<modelMessageGroup> list, @Nullable String idMessage) {
        if (idMessage == null) return false;
        for (modelMessageGroup row : list) {
            if (row != null && idMessage.equals(row.getIdMessage())) return true;
        }
        return false;
    }

    /**
     * Adds a message, at the top or after. At the top, the row that followed is redrawn: its avatar hides according to
     * the message before, now the new one (AD-63). After, no neighbour depends on the new one.
     */
    private static void append(List<modelMessageGroup> list, modelMessageGroup message, boolean reverseOrder,
                               List<MessageChange> changes) {
        if (reverseOrder) {
            list.add(0, message);
            changes.add(new MessageChange(Kind.INSERTED, 0, 1));
            if (list.size() > 1) changes.add(new MessageChange(Kind.CHANGED, 1, 1));
        } else {
            list.add(message);
            changes.add(new MessageChange(Kind.INSERTED, list.size() - 1, 1));
        }
    }

    /** Removes the waiting rows, from the end. */
    private static void dropWaitRows(List<modelMessageGroup> list, List<MessageChange> changes) {
        for (int i = list.size() - 1; i >= 0; i--) {
            if (list.get(i) == null) {
                list.remove(i);
                changes.add(new MessageChange(Kind.WAIT_ROW_REMOVED, i, 1));
            }
        }
    }
}
