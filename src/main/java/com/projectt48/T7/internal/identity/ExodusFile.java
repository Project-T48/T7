package com.projectt48.T7.internal.identity;

import com.projectt48.T7.identity.ExodusMove;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * What the Exodus keeps between two attempts, as the store keeps it: the signed move (the fields of T8's
 * {@code identity.PendingMove} before phase 2, name for name), or, before it, the receipt of the new server, kept just
 * before step 5 so that a lost answer can be asked again (review of 2026-12-08). Plain fields for Gson.
 */
public final class ExodusFile {

    private @Nullable String server;
    private @Nullable ArrayList<String> documents;
    private @Nullable ArrayList<String> receipt;

    /** For Gson. */
    @SuppressWarnings("unused")
    private ExodusFile() {
    }

    ExodusFile(ExodusMove move) {
        this.server = move.server();
        this.documents = new ArrayList<>(move.documents());
    }

    /** The receipt of {@code server}, before step 5. */
    static ExodusFile ofReceipt(String server, List<String> receipt) {
        final ExodusFile file = new ExodusFile();
        file.server = server;
        file.receipt = new ArrayList<>(receipt);
        return file;
    }

    /** The move, or {@code null} when a field is missing (a file written by another version cannot be carried). */
    @Nullable ExodusMove move() {
        if (server == null || server.isEmpty() || documents == null || documents.isEmpty()) return null;
        return new ExodusMove(server, documents);
    }

    /** The receipt kept before step 5, or {@code null} without one. */
    @Nullable List<String> receipt() {
        if (server == null || server.isEmpty() || receipt == null || receipt.isEmpty()) return null;
        return List.copyOf(receipt);
    }

    /** The new server the receipt or the move is for. */
    @Nullable String server() {
        return server;
    }
}
