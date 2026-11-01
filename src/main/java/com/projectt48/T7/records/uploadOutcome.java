/*
 *
 */
package com.projectt48.T7.records;

/**
 * What a client should do after one upload attempt, from the HTTP answer of HiF's resource server.
 *
 * <p>The rule of the contract: <strong>every 4xx and the 507 are permanent</strong> for the same
 * request, except the 401 (permanent until the user logs in again) and the 429 (permanent until the
 * delay given by the server has passed). The 500, every other 5xx and a network failure are
 * transient. The mapping itself is {@code resources.classifyUpload}.
 */
public enum uploadOutcome {

    /** The file is stored (200 or 201): use the returned path. */
    OK,

    /**
     * Try again later, the same request may succeed: the 429 (see {@code uploadResult.retryAfterSeconds}),
     * the 500 and other 5xx, and a request that never got an answer. Back off between attempts.
     */
    RETRY_LATER,

    /** The session is gone (401): log in again, then try once more. */
    LOGIN_AGAIN,

    /**
     * Do not send the same request again: a malformed name or folder (400), a forbidden session (403),
     * a file that is too large (413), a type that is not allowed (415), a full quota (507), any other 4xx.
     */
    FAIL
}
