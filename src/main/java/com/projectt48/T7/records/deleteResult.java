/*
 *
 */
package com.projectt48.T7.records;

/**
 * The answer of a {@code DELETE} of a user file, once classified.
 *
 * @param outcome           what to do next
 * @param status            the HTTP status, or {@code 0} when the request got no answer
 * @param retryAfterSeconds how long the server asks to wait (429 only), {@code 0} when it gave no
 *                          usable delay
 */
public record deleteResult(deleteOutcome outcome, int status, long retryAfterSeconds) {

    /** The result of a request that never got an answer: a transient failure. */
    public static deleteResult networkError() {
        return new deleteResult(deleteOutcome.RETRY_LATER, 0, 0);
    }

    /** True when the file is gone: deleted now, or already absent. */
    public boolean gone() {
        return outcome == deleteOutcome.DELETED || outcome == deleteOutcome.NOT_FOUND;
    }
}
