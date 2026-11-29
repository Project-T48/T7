package com.projectt48.T7.vigil;

import com.projectt48.T6.model.mesh.modelMeshMessage;
import com.projectt48.T7.host.Clock;
import com.projectt48.T7.host.Journal;
import com.projectt48.T7.interfaces.meshStore;
import com.projectt48.T7.internal.vigil.VigilArchive;
import org.jspecify.annotations.Nullable;

import java.io.File;
import java.util.List;

/**
 * The Vigils of one account on this device, in a folder the host gives (HiF SANS-SERVEUR.md): HiF keeps nothing of
 * them (T8 {@code MeshFiles} before phase 9 of HiF T8-VERS-T7.md, with the same files). The device seed is sealed by
 * the host ({@link Sealer}: the Keystore on Android); the charters and the messages are signed documents, kept as they
 * came. A Vigil keeps its messages 30 days at most: what is dropped raises a floor per author, so a member does not get
 * it again at the next catching up.
 */
public interface VigilFiles extends meshStore {

    /** Seals the device seed at rest: the host's secret keeping. */
    interface Sealer {

        /** The sealed text, or {@code null} when it cannot be sealed (nothing is kept then). */
        @Nullable String seal(String plain, String label);

        /** The open text, or {@code null} when it cannot be opened. */
        @Nullable String open(String sealed, String label);
    }

    /** The messages of a Vigil to show, oldest first: texts and names, read from what was checked and kept. */
    List<modelMeshMessage> timeline(String group);

    /** The files of {@code idUser} under {@code root} (the application's private folder). */
    static VigilFiles create(File root, String idUser, Sealer sealer, Clock clock, Journal journal) {
        return new VigilArchive(root, idUser, sealer, clock, journal);
    }

    /** Erases the Vigils of every account of this device (logout, owner 2026-11-15: they are lost with it). */
    static void eraseAll(File root, Journal journal) {
        VigilArchive.eraseAll(root, journal);
    }
}
