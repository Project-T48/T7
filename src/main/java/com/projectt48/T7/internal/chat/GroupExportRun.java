package com.projectt48.T7.internal.chat;

import com.projectt48.T7.chat.GroupExportRequest;
import com.projectt48.T7.chat.GroupExportResult;
import com.projectt48.T7.host.Journal;
import com.projectt48.T7.internal.host.Journals;
import com.projectt48.T7.internal.net.httpCall;
import com.projectt48.T7.internal.net.transport;

import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The export of groups on the client side (HiF EXPORT.md): asks HiF's {@code exportGroups} for the zip and writes it
 * into the host's stream as it arrives, then says whether the zip is whole.
 *
 * <p>HiF writes the summary last and the zip's central directory after it: a zip whose last bytes are not the end of a
 * central directory was cut, by the network or by HiF failing half way, and is reported {@code INCOMPLETE}.
 *
 * <p>Every step and every failure goes to the host's journal under {@value #TAG}: the number of groups, the flags, the
 * bytes, the outcome; never a group's content.
 */
public final class GroupExportRun {

    /** HiF's route. */
    public static final String ROUTE = "exportGroups";

    /** The journal's tag, the Logcat tag on Android. */
    public static final String TAG = "T7Export";

    private GroupExportRun() {
    }

    /**
     * Runs one export. Called on a thread that may wait: the answer streams for as long as HiF reads the groups.
     *
     * @param out the host's stream (a file the user chose); flushed, never closed
     */
    public static GroupExportResult run(transport transport, GroupExportRequest request, OutputStream out,
                                        Journal journal) {
        if (request.idGroups().size() > GroupExportRequest.MAX_GROUPS) {
            Journals.warn(journal, TAG, "export refused before sending: " + request.idGroups().size() + " groups, at most "
                    + GroupExportRequest.MAX_GROUPS, null);
            return new GroupExportResult(GroupExportResult.Outcome.REFUSED, 0, 0, "var");
        }
        Journals.info(journal, TAG, "export asked: " + (request.allGroups() ? "every group of the account"
                : request.idGroups().size() + " group(s)") + ", format " + request.format()
                + ", includeNoUserContent " + request.includeNoUserContent()
                + ", include13CircleContent " + request.include13CircleContent());

        final ZipTail tail = new ZipTail(out);
        final httpCall.downloadResponse response = transport.download(ROUTE, parameters(request), tail);
        final GroupExportResult result = classify(response, tail.whole());
        if (result.done()) {
            Journals.info(journal, TAG, "export done: " + result.bytes() + " bytes");
        } else {
            Journals.warn(journal, TAG, "export " + result.outcome() + " (HTTP " + response.code() + ", "
                    + response.failure() + (result.reason().isEmpty() ? "" : ", " + result.reason()) + ") after "
                    + result.bytes() + " bytes", null);
        }
        return result;
    }

    /** The fields of the route, in clear: the transport encrypts each. */
    static Map<String, String> parameters(GroupExportRequest request) {
        final Map<String, String> parameters = new LinkedHashMap<>();
        // left out for every group: HiF refuses an empty list rather than read it as « everything »
        if (!request.allGroups()) parameters.put("idGroups", String.join(",", request.idGroups()));
        parameters.put("includeNoUserContent", String.valueOf(request.includeNoUserContent()));
        parameters.put("include13CircleContent", String.valueOf(request.include13CircleContent()));
        parameters.put("format", request.format().name());
        return parameters;
    }

    /** What an answer means. Pure: the tests decide every case. */
    static GroupExportResult classify(httpCall.downloadResponse response, boolean wholeZip) {
        final long bytes = response.bytes();
        final String reason = response.body() == null ? "" : response.body().strip();
        if (response.failure() == httpCall.downloadFailure.SINK) {
            return new GroupExportResult(GroupExportResult.Outcome.WRITE_FAILED, bytes, 0, "sink");
        }
        final int code = response.code();
        if (code == 0) return new GroupExportResult(GroupExportResult.Outcome.NETWORK, bytes, 0, "network");
        if (code >= 200 && code < 300) {
            if (response.failure() == httpCall.downloadFailure.NETWORK) {
                return new GroupExportResult(GroupExportResult.Outcome.INCOMPLETE, bytes, 0, "network");
            }
            return wholeZip
                    ? new GroupExportResult(GroupExportResult.Outcome.DONE, bytes, 0, "")
                    : new GroupExportResult(GroupExportResult.Outcome.INCOMPLETE, bytes, 0, "server");
        }
        return switch (code) {
            case 401 -> new GroupExportResult(GroupExportResult.Outcome.SESSION, bytes, 0, reason);
            case 421 -> new GroupExportResult(GroupExportResult.Outcome.WRONG_SERVER, bytes, 0, reason);
            case 429 -> new GroupExportResult(GroupExportResult.Outcome.BUSY, bytes, retryAfter(response.retryAfter()), reason);
            case 400, 403, 405, 413 -> new GroupExportResult(GroupExportResult.Outcome.REFUSED, bytes, 0, reason);
            default -> new GroupExportResult(GroupExportResult.Outcome.UNAVAILABLE, bytes, 0,
                    reason.isEmpty() ? "http-" + code : reason);
        };
    }

    /** The delay of a 429, in seconds, at most an hour; a minute when HiF says none. */
    static long retryAfter(String header) {
        if (header == null) return 60;
        try {
            final long seconds = Long.parseLong(header.strip());
            return Math.max(1, Math.min(3600, seconds));
        } catch (NumberFormatException notSeconds) {
            return 60;
        }
    }

    /**
     * Passes the bytes on and keeps the last 22, where a zip without comment ends with its end of central directory
     * ({@code PK\5\6}).
     */
    static final class ZipTail extends FilterOutputStream {

        private static final int EOCD = 22;

        private final byte[] last = new byte[EOCD];
        private long count;

        ZipTail(OutputStream out) {
            super(out);
        }

        @Override
        public void write(int b) throws IOException {
            out.write(b);
            keep((byte) b);
        }

        @Override
        public void write(byte[] bytes, int offset, int length) throws IOException {
            out.write(bytes, offset, length);
            final int from = Math.max(offset, offset + length - EOCD);
            for (int i = from; i < offset + length; i++) keep(bytes[i]);
        }

        private void keep(byte b) {
            last[(int) (count % EOCD)] = b;
            count++;
        }

        @Override
        public void close() throws IOException {
            // the host closes its own stream
            flush();
        }

        /** Do the bytes end with the end of a zip's central directory? */
        boolean whole() {
            if (count < EOCD) return false;
            final int start = (int) (count % EOCD);
            return at(start) == 0x50 && at(start + 1) == 0x4B && at(start + 2) == 0x05 && at(start + 3) == 0x06;
        }

        private int at(int index) {
            return last[index % EOCD] & 0xFF;
        }
    }
}
