/*
 *
 */
package com.projectt48.T7.internal.net;

import com.projectt48.T7.net.Transfer;
import org.jspecify.annotations.Nullable;

import java.io.File;
import java.io.OutputStream;
import java.util.Map;

/**
 * How T7 speaks HTTP: the seam between the protocol (encrypted form, T10-rest JSON, uploads) and the engine. The
 * only implementation is {@link OkHttpNetwork}; the tests of T7 plug their scripted servers here.
 *
 * <p>It is used from several threads and never throws for a cut network: that is an ordinary case, rendered by
 * {@link httpResponse#networkError()} and written to the network's journal.
 */
public interface httpCall {

    /**
     * Sends a POST in {@code application/x-www-form-urlencoded}.
     *
     * @param headers the headers to set, session token included
     * @param form    the fields of the form, already encrypted by T7
     */
    httpResponse post(String url, Map<String, String> headers, Map<String, String> form);

    /**
     * Sends a request whose body is JSON (or that has none) and reads the answer: what T10-rest speaks (login,
     * session, logout). The body travels in clear inside TLS; the caller requires {@code https://}. A refusal of the
     * server (4xx, 5xx) gives its code and its body ({@code application/problem+json}) like any answer.
     *
     * @param method   {@code GET} or {@code POST}
     * @param jsonBody the JSON body, or {@code null} for a request without one
     */
    default httpResponse request(String method, String url, Map<String, String> headers, @Nullable String jsonBody) {
        throw new UnsupportedOperationException("this transport does not send JSON");
    }

    /**
     * Prepares the sending of a file in {@code multipart/form-data}: the fields first, then the file. Nothing leaves
     * before {@link pendingUpload#await()}.
     */
    default pendingUpload upload(String url, Map<String, String> headers, Map<String, String> fields, filePart file,
                                 Transfer.@Nullable Progress progress) {
        throw new UnsupportedOperationException("this transport does not send files");
    }

    /**
     * Sends a POST in {@code application/x-www-form-urlencoded} whose answer is a file (HiF {@code exportGroups}): on a
     * 2xx the body is copied into {@code sink} as it arrives, never held whole; on another status at most 64 KB of it is
     * read as text, the reason of the refusal. The sink is flushed, never closed.
     *
     * @param sink where the file goes, given by the host
     */
    default downloadResponse download(String url, Map<String, String> headers, Map<String, String> form,
                                      OutputStream sink) {
        throw new UnsupportedOperationException("this transport does not download files");
    }

    /**
     * What a download gives back.
     *
     * @param code       the HTTP status, {@code 0} when the request did not get an answer
     * @param bytes      the bytes written into the sink
     * @param body       the text of a refusal (not a 2xx), {@code null} otherwise
     * @param retryAfter the {@code Retry-After} header, when there is one
     * @param failure    what stopped the copy, if anything
     */
    record downloadResponse(int code, long bytes, @Nullable String body, @Nullable String retryAfter,
                            downloadFailure failure) {

        public static downloadResponse networkError() {
            return new downloadResponse(0, 0, null, null, downloadFailure.NETWORK);
        }

        public boolean successful() {
            return code >= 200 && code < 300 && failure == downloadFailure.NONE;
        }
    }

    /** What stopped a download. */
    enum downloadFailure {
        /** Nothing: the whole body was copied (or a refusal was read). */
        NONE,
        /** No answer, or the answer was cut while it was being copied. */
        NETWORK,
        /** The host's sink refused the bytes (full disk, file closed). */
        SINK
    }

    /** The file part of an upload. */
    record filePart(String field, String fileName, File file, String mediaType) {
    }

    /** An upload ready to leave. */
    interface pendingUpload {
        /** Sends and waits for the answer; the body is read only for a success, and at most 64 KB of it. */
        httpResponse await();

        /** Stops the sending from any thread: {@link #await()} gives a network error. */
        void cancel();
    }

    /**
     * What a call gives back: a code and a body, or the failure of the network.
     *
     * @param code       the HTTP status, or {@code 0} when the request did not get an answer
     * @param body       the body of the answer, {@code null} when the network failed
     * @param retryAfter the {@code Retry-After} header of the answer, when there is one
     * @param contents   the side of the account as HiF says it ({@link ContentsWatch#HEADER}), when it does
     */
    record httpResponse(int code, @Nullable String body, @Nullable String retryAfter, @Nullable String contents) {

        public httpResponse(int code, @Nullable String body, @Nullable String retryAfter) {
            this(code, body, retryAfter, null);
        }

        public httpResponse(int code, @Nullable String body) {
            this(code, body, null);
        }

        public static httpResponse networkError() {
            return new httpResponse(0, null);
        }

        public boolean networkDown() {
            return code == 0;
        }

        public boolean successful() {
            return code >= 200 && code < 300;
        }
    }
}
