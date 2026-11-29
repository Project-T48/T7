package com.projectt48.T7.internal.identity;

import com.projectt48.T7.identity.ExodusMove;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;

/**
 * The signed move as the store keeps it: the fields of T8's {@code identity.PendingMove} before phase 2, name for
 * name. Plain fields for Gson.
 */
public final class ExodusFile {

    private @Nullable String server;
    private @Nullable ArrayList<String> documents;

    /** For Gson. */
    @SuppressWarnings("unused")
    private ExodusFile() {
    }

    ExodusFile(ExodusMove move) {
        this.server = move.server();
        this.documents = new ArrayList<>(move.documents());
    }

    /** The move, or {@code null} when a field is missing (a file written by another version cannot be carried). */
    @Nullable ExodusMove move() {
        if (server == null || server.isEmpty() || documents == null || documents.isEmpty()) return null;
        return new ExodusMove(server, documents);
    }
}
