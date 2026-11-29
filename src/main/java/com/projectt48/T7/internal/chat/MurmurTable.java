package com.projectt48.T7.internal.chat;

import com.projectt48.T7.chat.MurmurBoard;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/** The {@link MurmurBoard}: per Temple and group, each typist and when it was last heard, in the order they began. */
public final class MurmurTable implements MurmurBoard {

    private final Map<String, LinkedHashMap<String, Long>> board = new HashMap<>();
    private final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<>();

    @Override
    public void addListener(Listener listener) {
        listeners.addIfAbsent(listener);
    }

    @Override
    public void removeListener(Listener listener) {
        listeners.remove(listener);
    }

    private static String key(String server, String idGroup) {
        return server + "\n" + idGroup;
    }

    @Override
    public boolean heard(String server, String idGroup, String idUser, long now) {
        final boolean began;
        synchronized (board) {
            final LinkedHashMap<String, Long> typists = board.computeIfAbsent(key(server, idGroup),
                    k -> new LinkedHashMap<>());
            final Long last = typists.get(idUser);
            began = last == null || now - last >= MAX_AGE_MS;
            // a typing that begins again goes to the end of the line
            if (began) typists.remove(idUser);
            typists.put(idUser, now);
        }
        if (began) changed(server, idGroup);
        return began;
    }

    @Override
    public void ended(String server, String idGroup, String idUser) {
        final boolean removed;
        synchronized (board) {
            final LinkedHashMap<String, Long> typists = board.get(key(server, idGroup));
            removed = typists != null && typists.remove(idUser) != null;
            if (typists != null && typists.isEmpty()) board.remove(key(server, idGroup));
        }
        if (removed) changed(server, idGroup);
    }

    @Override
    public List<String> typists(String server, String idGroup, long now) {
        final List<String> live = new ArrayList<>();
        synchronized (board) {
            final LinkedHashMap<String, Long> typists = board.get(key(server, idGroup));
            if (typists == null) return live;
            final Iterator<Map.Entry<String, Long>> entries = typists.entrySet().iterator();
            while (entries.hasNext()) {
                final Map.Entry<String, Long> entry = entries.next();
                if (now - entry.getValue() >= MAX_AGE_MS) entries.remove();
                else live.add(entry.getKey());
            }
            if (typists.isEmpty()) board.remove(key(server, idGroup));
        }
        return live;
    }

    @Override
    public void removeAuthor(String server, String idUser) {
        final List<String> groups = new ArrayList<>();
        synchronized (board) {
            final String prefix = server + "\n";
            final Iterator<Map.Entry<String, LinkedHashMap<String, Long>>> entries = board.entrySet().iterator();
            while (entries.hasNext()) {
                final Map.Entry<String, LinkedHashMap<String, Long>> entry = entries.next();
                if (!entry.getKey().startsWith(prefix) || entry.getValue().remove(idUser) == null) continue;
                groups.add(entry.getKey().substring(prefix.length()));
                if (entry.getValue().isEmpty()) entries.remove();
            }
        }
        for (String idGroup : groups) changed(server, idGroup);
    }

    @Override
    public void clearServer(String server) {
        final List<String> groups = new ArrayList<>();
        synchronized (board) {
            final String prefix = server + "\n";
            final Iterator<String> keys = board.keySet().iterator();
            while (keys.hasNext()) {
                final String key = keys.next();
                if (!key.startsWith(prefix)) continue;
                groups.add(key.substring(prefix.length()));
                keys.remove();
            }
        }
        for (String idGroup : groups) changed(server, idGroup);
    }

    private void changed(String server, String idGroup) {
        for (Listener listener : listeners) listener.murmurChanged(server, idGroup);
    }
}
