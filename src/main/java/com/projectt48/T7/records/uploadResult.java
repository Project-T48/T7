/*
 *
 */
package com.projectt48.T7.records;

import org.jspecify.annotations.Nullable;

/**
 * The answer of an upload, once classified.
 *
 * @param outcome           what to do next
 * @param status            the HTTP status, or {@code 0} when the request got no answer
 * @param retryAfterSeconds how long the server asks to wait (429 only), {@code 0} when it gave no
 *                          usable delay: the client then applies its own back-off
 * @param path              the path the file is stored under, as the server returned it
 *                          ({@code RessourceUser/<idUser>/<dir>/<name>}), or {@code null} when the
 *                          answer carries none or an unusable one. This is the path to announce.
 * @param size              the stored size in bytes, {@code -1} when the answer does not say
 */
public record uploadResult(uploadOutcome outcome, int status, long retryAfterSeconds,
                           @Nullable String path, long size) {

    /** The result of a request that never got an answer: a transient failure. */
    public static uploadResult networkError() {
        return new uploadResult(uploadOutcome.RETRY_LATER, 0, 0, null, -1);
    }

    /** True when the file is stored. */
    public boolean successful() {
        return outcome == uploadOutcome.OK;
    }
}
