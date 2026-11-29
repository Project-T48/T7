package com.projectt48.T7.internal.chat;

import com.projectt48.T7.chat.LimboText;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;

/**
 * The texts waiting, oldest first, as the store holds them. A group's texts leave in the order they were written:
 * the first one of a group is always the next one sent.
 */
final class LimboQueue {
    private final ArrayList<LimboText> texts = new ArrayList<>();

    /** @param stored the store's list ({@code null} without one); incomplete entries are left out */
    LimboQueue(@Nullable List<LimboFile> stored) {
        if (stored == null) return;
        for (LimboFile file : stored) {
            final LimboText text = file == null ? null : file.text();
            if (text != null) texts.add(text);
        }
    }

    List<LimboText> entries() {
        return new ArrayList<>(texts);
    }

    List<LimboFile> files() {
        final List<LimboFile> files = new ArrayList<>();
        for (LimboText text : texts) files.add(LimboFile.of(text));
        return files;
    }

    /** Adds at the end; a text already kept (same message id) is not kept twice. */
    void add(LimboText text) {
        for (LimboText kept : texts) if (kept.idMessage().equals(text.idMessage())) return;
        texts.add(text);
    }

    /** The next text of the group for this account, or {@code null}. */
    @Nullable LimboText next(String idGroup, String idUser) {
        for (LimboText text : texts) if (text.idGroup().equals(idGroup) && text.idUser().equals(idUser)) return text;
        return null;
    }

    boolean remove(String idMessage) {
        return texts.removeIf(text -> text.idMessage().equals(idMessage));
    }

    /**
     * Drops the texts of another account: they cannot be sent with this session. The logout erases the store, so
     * only a store left by a crash during a logout can hold some.
     */
    boolean keepOnly(String idUser) {
        return texts.removeIf(text -> !text.idUser().equals(idUser));
    }

    /** The groups with a text of this account, in the order of their oldest text. */
    List<String> groups(String idUser) {
        final LinkedHashSet<String> groups = new LinkedHashSet<>();
        for (LimboText text : texts) if (text.idUser().equals(idUser)) groups.add(text.idGroup());
        return new ArrayList<>(groups);
    }

    /** Gives up the group's texts of this account; returns how many. */
    int removeGroup(String idGroup, String idUser) {
        final int before = texts.size();
        texts.removeIf(text -> text.idGroup().equals(idGroup) && text.idUser().equals(idUser));
        return before - texts.size();
    }

    /** How many texts of this account wait in the group. */
    static int count(List<LimboText> texts, @Nullable String idGroup, @Nullable String idUser) {
        int count = 0;
        for (LimboText text : texts) {
            if (Objects.equals(text.idGroup(), idGroup) && Objects.equals(text.idUser(), idUser)) count++;
        }
        return count;
    }

    /** The words of the texts of this account waiting in the group, oldest first. */
    static List<String> words(List<LimboText> texts, @Nullable String idGroup, @Nullable String idUser) {
        final List<String> words = new ArrayList<>();
        for (LimboText text : texts) {
            if (Objects.equals(text.idGroup(), idGroup) && Objects.equals(text.idUser(), idUser)) words.add(text.text());
        }
        return words;
    }
}
