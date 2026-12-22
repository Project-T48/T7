/*
 *
 */
package com.projectt48.T7.interfaces;

import org.jspecify.annotations.Nullable;

/**
 * Where the host stores the session secrets.
 *
 * <p>This is the first of the points where T7 refuses to decide in its host's place: an Android application will
 * write in its encrypted preferences, a web application in its server session, a test in memory. T7 only knows these
 * four methods — this is what lets it depend neither on the Android SDK nor on a container.
 *
 * <p>Two secrets, two lifetimes:
 * <ul>
 *   <li>the <strong>session token</strong>, obtained at login and presented at each call; it falls with
 *       the session;</li>
 *   <li>the <strong>device token</strong>, which survives logins: it is what tells a device already seen
 *       from an unknown one, and avoids an extra check at each return.</li>
 * </ul>
 *
 * <p>Implementations must support being called from several threads: T7 writes the token from the thread that did the
 * login, and reads it from each call.
 */
public interface sessionStorage {

    /**
     * @return the session token, or {@code null} if no session is open
     */
    @Nullable
    String sessionToken();

    /**
     * Records the session token. {@code null} erases it — this is what a sign-out does.
     */
    void sessionToken(@Nullable String token);

    /**
     * @return the device token already obtained, or {@code null} if this device is unknown to the server
     */
    @Nullable
    String deviceToken();

    /**
     * Records the device token returned by the server.
     */
    void deviceToken(@Nullable String token);

    /**
     * The renewal token: handed over at login, it reopens a session the server has lost (restart) or let expire,
     * without asking for the password again. It changes at each use and the server revokes it on sign-out. It is the
     * most durable of the three secrets: to be stored encrypted.
     *
     * <p>By default, a host that does not store it never has one: a lost session stays lost, as before.
     *
     * @return the renewal token, or {@code null}
     */
    default @Nullable String renewalToken() {
        return null;
    }

    /**
     * Records the renewal token; {@code null} erases it.
     */
    default void renewalToken(@Nullable String token) {
    }
}
