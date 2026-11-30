package com.projectt48.T7.chat;

/**
 * What became of an export of groups (HiF EXPORT.md). Only {@link Outcome#DONE} leaves a whole zip in the host's file;
 * after any other outcome the host should delete the file it opened, which holds nothing or a cut zip.
 *
 * @param outcome           what happened
 * @param bytes             the bytes written into the host's file
 * @param retryAfterSeconds for {@link Outcome#BUSY}: when to try again, {@code 0} otherwise
 * @param reason            HiF's word for a refusal ({@code var}, {@code account}, {@code busy}, {@code sql}), or what
 *                          went wrong on this side; empty for {@link Outcome#DONE}
 */
public record GroupExportResult(Outcome outcome, long bytes, long retryAfterSeconds, String reason) {

    public GroupExportResult {
        if (outcome == null) outcome = Outcome.UNAVAILABLE;
        if (reason == null) reason = "";
        if (retryAfterSeconds < 0) retryAfterSeconds = 0;
    }

    /** What happened to an export. */
    public enum Outcome {
        /** The whole zip is in the host's file, its summary last. */
        DONE,
        /** The zip started but was cut (network, or HiF failed while writing it): the file is not usable. */
        INCOMPLETE,
        /** HiF refused the request (a field invalid, or not an account's session): not worth trying again as is. */
        REFUSED,
        /** The session is lost and could not be renewed: sign in again. */
        SESSION,
        /** Too many exports in a short time: try again after {@link #retryAfterSeconds()}. */
        BUSY,
        /** HiF could not read the groups (database down) or failed: try again later. */
        UNAVAILABLE,
        /** No answer from HiF: try again when the network is back. */
        NETWORK,
        /** The host's file refused the bytes (full storage, file closed). */
        WRITE_FAILED,
        /** Another server answered than the one meant (HiF 421). */
        WRONG_SERVER
    }

    /** The whole zip is in the host's file. */
    public boolean done() {
        return outcome == Outcome.DONE;
    }
}
