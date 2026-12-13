package com.projectt48.T7.internal.vigil;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.projectt48.T6.enums.enumIdentityDocument;
import com.projectt48.T6.model.mesh.modelMeshMessage;
import com.projectt48.T7.host.Clock;
import com.projectt48.T7.host.Journal;
import com.projectt48.T7.internal.host.Journals;
import com.projectt48.T7.part.meshDocument;
import com.projectt48.T7.vigil.VigilFiles;
import org.jspecify.annotations.Nullable;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * The {@link VigilFiles}: T8's {@code MeshFiles} before phase 9 of HiF T8-VERS-T7.md, with the same folders, the same
 * files and the same JSON (Gson here, Android's org.json there), so that nothing kept on a phone is lost.
 *
 * <ul>
 *   <li>{@code mesh-<hash>-<account>/state.json}: {@code seed} (sealed by the host), {@code certificate},
 *       {@code keys} (HiF's public keys by kid), {@code charters} (by group);</li>
 *   <li>{@code msg-<group>.json}: {@code floors} (by author) and {@code authors} (by author, by number:
 *       [message, certificate, iat]);</li>
 *   <li>{@code med-<group>.<author>.<number>.bin}: the bytes of a media message (2026-12-13), dropped with it.</li>
 * </ul>
 */
public final class VigilArchive implements VigilFiles {

    private static final String TAG = "MeshFiles";
    static final long KEEP_MILLIS = 30L * 24 * 3600 * 1000;
    private static final String SEED_LABEL = "mesh.device";
    /** The folders of the accounts start with it. */
    static final String PREFIX = "mesh-";

    private final File dir;
    private final Sealer sealer;
    private final Clock clock;
    private final Journal journal;
    private JsonObject state;
    private final Map<String, Group> groups = new HashMap<>();

    /** The messages of one Vigil: by author, by number, {message, certificate, iat}; and the floors. */
    private static final class Group {
        final Map<String, TreeMap<Long, String[]>> messages = new HashMap<>();
        final Map<String, Long> floors = new HashMap<>();
    }

    public VigilArchive(File root, String idUser, Sealer sealer, Clock clock, Journal journal) {
        this.dir = new File(root, PREFIX + Integer.toHexString(idUser.hashCode()) + "-" + safe(idUser));
        this.sealer = sealer;
        this.clock = clock;
        this.journal = journal;
        if (!dir.isDirectory() && !dir.mkdirs()) Journals.warn(journal, TAG, "cannot create " + dir, null);
        this.state = readJson(new File(dir, "state.json"));
    }

    /** Erases the Vigils of every account of this device (logout, owner 2026-11-15). */
    public static void eraseAll(File root, Journal journal) {
        final File[] folders = root.listFiles((folder, name) -> name.startsWith(PREFIX));
        if (folders == null) return;
        for (File folder : folders) {
            final File[] files = folder.listFiles();
            if (files != null) {
                for (File file : files) {
                    if (!file.delete()) Journals.warn(journal, TAG, "cannot delete " + file.getName(), null);
                }
            }
            if (!folder.delete()) Journals.warn(journal, TAG, "cannot delete " + folder.getName(), null);
        }
    }

    // ------------------------------------------------------------------ the device

    @Override
    public synchronized byte @Nullable [] deviceSeed() {
        final @Nullable String sealed = text(state, "seed");
        if (sealed == null) return null;
        final @Nullable String open = sealer.open(sealed, SEED_LABEL);
        if (open == null) return null;
        try {
            return Base64.getDecoder().decode(open);
        } catch (IllegalArgumentException unreadable) {
            Journals.warn(journal, TAG, "unreadable seed", unreadable);
            return null;
        }
    }

    @Override
    public synchronized void deviceSeed(byte[] seed) {
        final @Nullable String sealed = sealer.seal(Base64.getEncoder().encodeToString(seed), SEED_LABEL);
        if (sealed == null) return;
        state.addProperty("seed", sealed);
        // a new key: the old certificate certifies another key
        state.remove("certificate");
        saveState();
    }

    @Override
    public synchronized @Nullable String certificate() {
        return text(state, "certificate");
    }

    @Override
    public synchronized void certificate(String certificate) {
        state.addProperty("certificate", certificate);
        saveState();
    }

    @Override
    public synchronized Map<String, String> serverKeys() {
        return strings(object(state, "keys"));
    }

    @Override
    public synchronized void serverKeys(Map<String, String> keys) {
        final JsonObject json = new JsonObject();
        for (Map.Entry<String, String> key : keys.entrySet()) json.addProperty(key.getKey(), key.getValue());
        state.add("keys", json);
        saveState();
    }

    // ------------------------------------------------------------------ charters

    @Override
    public synchronized List<String> charters() {
        return new ArrayList<>(strings(object(state, "charters")).values());
    }

    @Override
    public synchronized void charter(String group, String charter) {
        @Nullable JsonObject charters = object(state, "charters");
        if (charters == null) charters = new JsonObject();
        charters.addProperty(group, charter);
        state.add("charters", charters);
        saveState();
    }

    @Override
    public synchronized void forget(String group) {
        final @Nullable JsonObject charters = object(state, "charters");
        if (charters != null) charters.remove(group);
        saveState();
        groups.remove(group);
        final File messages = messagesFile(group);
        if (messages.exists() && !messages.delete()) Journals.warn(journal, TAG, "cannot delete " + messages, null);
        final String prefix = "med-" + safe(group) + ".";
        final File[] media = dir.listFiles((folder, name) -> name.startsWith(prefix));
        if (media != null) {
            for (File file : media) {
                if (!file.delete()) Journals.warn(journal, TAG, "cannot delete " + file.getName(), null);
            }
        }
    }

    // ------------------------------------------------------------------ media

    @Override
    public synchronized void media(String group, String author, long seq, byte[] bytes) {
        final File file = mediaFile(group, author, seq);
        final File next = new File(file.getPath() + ".new");
        try (FileOutputStream out = new FileOutputStream(next)) {
            out.write(bytes);
            out.getFD().sync();
        } catch (IOException failed) {
            Journals.warn(journal, TAG, "cannot write " + file.getName() + " : " + failed, null);
            return;
        }
        try {
            Files.move(next.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException failed) {
            Journals.warn(journal, TAG, "cannot replace " + file.getName() + " : " + failed, null);
        }
    }

    @Override
    public synchronized byte @Nullable [] media(String group, String author, long seq) {
        final File file = mediaFile(group, author, seq);
        if (!file.isFile()) return null;
        try {
            return Files.readAllBytes(file.toPath());
        } catch (IOException unreadable) {
            Journals.warn(journal, TAG, "unreadable " + file.getName() + " : " + unreadable, null);
            return null;
        }
    }

    private File mediaFile(String group, String author, long seq) {
        return new File(dir, "med-" + safe(group) + "." + safe(author) + "." + seq + ".bin");
    }

    // ------------------------------------------------------------------ messages

    @Override
    public synchronized boolean message(String group, String author, long seq, String message, String certificate) {
        final Group held = load(group);
        if (seq <= held.floors.getOrDefault(author, 0L)) return false;
        final TreeMap<Long, String[]> byAuthor = held.messages.computeIfAbsent(author, a -> new TreeMap<>());
        if (byAuthor.containsKey(seq)) return false;
        byAuthor.put(seq, new String[]{message, certificate, Long.toString(iatOf(message))});
        save(group, held);
        return true;
    }

    @Override
    public synchronized List<String[]> messagesAfter(String group, String author, long seq) {
        final @Nullable TreeMap<Long, String[]> byAuthor = load(group).messages.get(author);
        if (byAuthor == null) return Collections.emptyList();
        final List<String[]> after = new ArrayList<>();
        for (String[] kept : byAuthor.tailMap(seq, false).values()) after.add(new String[]{kept[0], kept[1]});
        return after;
    }

    @Override
    public synchronized Map<String, Long> held(String group) {
        final Group held = load(group);
        final Map<String, Long> upTo = new HashMap<>(held.floors);
        for (Map.Entry<String, TreeMap<Long, String[]>> author : held.messages.entrySet()) {
            long seq = held.floors.getOrDefault(author.getKey(), 0L);
            while (author.getValue().containsKey(seq + 1)) seq++;
            upTo.put(author.getKey(), seq);
        }
        return upTo;
    }

    @Override
    public synchronized List<modelMeshMessage> timeline(String group) {
        final List<modelMeshMessage> all = new ArrayList<>();
        for (TreeMap<Long, String[]> byAuthor : load(group).messages.values()) {
            for (String[] kept : byAuthor.values()) {
                final @Nullable modelMeshMessage message = read(kept[0]);
                if (message != null) all.add(message);
            }
        }
        all.sort((a, b) -> a.iat() != b.iat() ? Long.compare(a.iat(), b.iat())
                : a.author().equals(b.author()) ? Long.compare(a.seq(), b.seq()) : a.author().compareTo(b.author()));
        return all;
    }

    // ------------------------------------------------------------------ files

    private Group load(String groupId) {
        @Nullable Group held = groups.get(groupId);
        if (held != null) return held;
        held = new Group();
        final JsonObject json = readJson(messagesFile(groupId));
        final @Nullable JsonObject floors = object(json, "floors");
        if (floors != null) {
            for (Map.Entry<String, JsonElement> floor : floors.entrySet()) {
                held.floors.put(floor.getKey(), number(floor.getValue()));
            }
        }
        final @Nullable JsonObject authors = object(json, "authors");
        final long oldest = clock.now() - KEEP_MILLIS;
        if (authors != null) {
            for (Map.Entry<String, JsonElement> author : authors.entrySet()) {
                if (!author.getValue().isJsonObject()) continue;
                final TreeMap<Long, String[]> kept = new TreeMap<>();
                for (Map.Entry<String, JsonElement> bySeq : author.getValue().getAsJsonObject().entrySet()) {
                    if (!bySeq.getValue().isJsonArray()) continue;
                    final JsonArray entry = bySeq.getValue().getAsJsonArray();
                    if (entry.size() < 3) continue;
                    final long seq;
                    try {
                        seq = Long.parseLong(bySeq.getKey());
                    } catch (NumberFormatException unreadable) {
                        continue;
                    }
                    kept.put(seq, new String[]{string(entry.get(0)), string(entry.get(1)), string(entry.get(2))});
                }
                // too old: dropped from the oldest, the floor rises
                while (!kept.isEmpty() && parse(kept.firstEntry().getValue()[2]) < oldest) {
                    held.floors.merge(author.getKey(), kept.firstKey(), Math::max);
                    // the bytes of a media go with their message
                    final File media = mediaFile(groupId, author.getKey(), kept.firstKey());
                    if (media.exists() && !media.delete()) {
                        Journals.warn(journal, TAG, "cannot delete " + media.getName(), null);
                    }
                    kept.pollFirstEntry();
                }
                if (!kept.isEmpty()) held.messages.put(author.getKey(), kept);
            }
        }
        groups.put(groupId, held);
        return held;
    }

    private void save(String groupId, Group held) {
        final JsonObject json = new JsonObject();
        final JsonObject floors = new JsonObject();
        for (Map.Entry<String, Long> floor : held.floors.entrySet()) floors.addProperty(floor.getKey(), floor.getValue());
        json.add("floors", floors);
        final JsonObject authors = new JsonObject();
        for (Map.Entry<String, TreeMap<Long, String[]>> author : held.messages.entrySet()) {
            final JsonObject bySeq = new JsonObject();
            for (Map.Entry<Long, String[]> kept : author.getValue().entrySet()) {
                final JsonArray entry = new JsonArray();
                for (String part : kept.getValue()) entry.add(part);
                bySeq.add(Long.toString(kept.getKey()), entry);
            }
            authors.add(author.getKey(), bySeq);
        }
        json.add("authors", authors);
        writeJson(messagesFile(groupId), json);
    }

    private void saveState() {
        writeJson(new File(dir, "state.json"), state);
    }

    private File messagesFile(String group) {
        return new File(dir, "msg-" + safe(group) + ".json");
    }

    private JsonObject readJson(File file) {
        if (!file.isFile()) return new JsonObject();
        try (InputStream in = new FileInputStream(file)) {
            final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            final byte[] buffer = new byte[8192];
            int read;
            while ((read = in.read(buffer)) > 0) bytes.write(buffer, 0, read);
            final JsonElement json = JsonParser.parseString(new String(bytes.toByteArray(), StandardCharsets.UTF_8));
            if (json.isJsonObject()) return json.getAsJsonObject();
            Journals.warn(journal, TAG, "unreadable " + file.getName() + " : not an object", null);
            return new JsonObject();
        } catch (IOException | JsonParseException | IllegalStateException unreadable) {
            Journals.warn(journal, TAG, "unreadable " + file.getName() + " : " + unreadable, null);
            return new JsonObject();
        }
    }

    /** Written aside, then moved in place: a cut while writing leaves the previous file whole. */
    private void writeJson(File file, JsonObject json) {
        final File next = new File(file.getPath() + ".new");
        try (FileOutputStream out = new FileOutputStream(next)) {
            out.write(json.toString().getBytes(StandardCharsets.UTF_8));
            out.getFD().sync();
        } catch (IOException failed) {
            Journals.warn(journal, TAG, "cannot write " + file.getName() + " : " + failed, null);
            return;
        }
        try {
            try {
                Files.move(next.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException notAtomic) {
                Files.move(next.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException failed) {
            Journals.warn(journal, TAG, "cannot replace " + file.getName() + " : " + failed, null);
        }
    }

    private static @Nullable JsonObject object(JsonObject parent, String key) {
        final @Nullable JsonElement value = parent.get(key);
        return value != null && value.isJsonObject() ? value.getAsJsonObject() : null;
    }

    /** A text value, as org.json's {@code optString(key, null)} read it: absent or null is {@code null}. */
    private static @Nullable String text(JsonObject parent, String key) {
        final @Nullable JsonElement value = parent.get(key);
        if (value == null || value.isJsonNull()) return null;
        return value.isJsonPrimitive() ? value.getAsString() : value.toString();
    }

    private static String string(@Nullable JsonElement value) {
        if (value == null || value.isJsonNull()) return "";
        return value.isJsonPrimitive() ? value.getAsString() : value.toString();
    }

    private static long number(JsonElement value) {
        try {
            return value.isJsonPrimitive() ? value.getAsLong() : 0;
        } catch (NumberFormatException unreadable) {
            return 0;
        }
    }

    private static Map<String, String> strings(@Nullable JsonObject object) {
        final Map<String, String> map = new LinkedHashMap<>();
        if (object == null) return map;
        for (Map.Entry<String, JsonElement> entry : object.entrySet()) {
            final @Nullable String value = text(object, entry.getKey());
            if (value != null) map.put(entry.getKey(), value);
        }
        return map;
    }

    private static @Nullable modelMeshMessage read(String compact) {
        try {
            return meshDocument.parse(compact).requireType(enumIdentityDocument.meshMessage)
                    .content(modelMeshMessage.class);
        } catch (meshDocument.refused unreadable) {
            return null;
        }
    }

    private long iatOf(String compact) {
        final @Nullable modelMeshMessage message = read(compact);
        return message == null ? clock.now() : message.iat();
    }

    private static long parse(String number) {
        try {
            return Long.parseLong(number);
        } catch (NumberFormatException unreadable) {
            return 0;
        }
    }

    /** A name safe for a file: letters, digits, - and _ only. */
    private static String safe(String text) {
        return text.replaceAll("[^A-Za-z0-9_-]", "_");
    }
}
