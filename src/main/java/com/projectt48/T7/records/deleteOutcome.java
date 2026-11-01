/*
 *
 */
package com.projectt48.T7.records;

/**
 * What a client should do after one {@code DELETE} of a user file, from the HTTP answer of HiF's
 * resource server. The mapping itself is {@code resources.classifyDelete}.
 */
public enum deleteOutcome {

    /** The file is deleted (204): forget its path. */
    DELETED,

    /**
     * The server has no such file for this user (404): malformed path, no such file, a folder, or a
     * path of another user (the server does not say which). For the owner's own file this means it is
     * already gone, so the host usually treats it as done.
     */
    NOT_FOUND,

    /** The session is gone (401): log in again, then try once more. */
    LOGIN_AGAIN,

    /** Try again later: the 429 (see {@code deleteResult.retryAfterSeconds}), the 5xx, no answer. */
    RETRY_LATER,

    /** Do not send the same request again: the 403 (the internal session owns no files) or any other 4xx. */
    FAIL
}
