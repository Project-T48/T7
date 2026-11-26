package com.projectt48.T7.net;

import com.projectt48.T7.records.uploadResult;

/** A file being sent to a Temple's resource server, from {@code resources().upload}. */
public interface Transfer {

    /** How far the sending went. Called on the thread that waits for {@link #result()}, often: keep it short. */
    @FunctionalInterface
    interface Progress {
        /**
         * @param bytes the bytes of the request written so far
         * @param total the size of the whole request, or {@code -1} when it is unknown
         */
        void sent(long bytes, long total);
    }

    /**
     * Sends the file and waits for the answer of the server, classified by {@code resources.classifyUpload}: a cut
     * network or a {@link #cancel()} is {@link uploadResult#networkError()}. Called once, on a thread that may wait.
     */
    uploadResult result();

    /** Stops the sending, from any thread: {@link #result()} then gives a network error. */
    void cancel();
}
