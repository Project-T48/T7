package com.projectt48.T7.chat;

import com.projectt48.T6.model.modelUserWs;
import com.projectt48.T7.internal.chat.UserTable;
import org.jspecify.annotations.Nullable;

import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * The directory of the public profiles a Temple's stream gave: the members of a group, the authors of the messages,
 * the account itself. Filled by the stream (the answer to a request of profiles) and by the screens that load profiles
 * themselves; read by the display, the services and the Orb, from every thread: thread-safe.
 *
 * <ul>
 *   <li>{@link #peek} reads, and does nothing else;</li>
 *   <li>{@link #await} reads, asks for what is missing and waits for the answer when the thread may;</li>
 *   <li>{@link #request} asks for what is missing, and waits the same way;</li>
 *   <li>{@link #put} and {@link #putAll} file what the server gave.</li>
 * </ul>
 *
 * <p>T8 {@code session.UserDirectory} and {@code StreamUserDirectory} before phase 2 of HiF T8-VERS-T7.md.
 */
public interface UserDirectory {

    /**
     * What the directory asks of the outside to request profiles: whether a request can leave, and making it leave. The
     * answer does not come back here: it comes through the stream, which files it with {@link UserDirectory#put}.
     */
    interface Requester {

        /** True when a request can leave: the stream is open and its session key came. */
        boolean canRequest();

        /** Sends the request of these profiles; returns at once. */
        void send(List<String> idUsers);
    }

    /**
     * A directory that waits at most five seconds for an answer, and never asks for a profile again within five
     * seconds.
     *
     * @param onUiThread true when the calling thread is the display's: it never waits
     */
    static UserDirectory create(Requester requester, BooleanSupplier onUiThread) {
        return new UserTable(requester, onUiThread);
    }

    /** The profile if it is in memory already, without asking anyone; callable from anywhere. */
    @Nullable modelUserWs peek(@Nullable String idUser);

    /**
     * The profile of an account, asked of the server when it is not known yet. On a worker thread the call waits for
     * the answer, five seconds at most; on the display's or the stream's thread it never waits: the request leaves, and
     * the call returns the profile already known or {@code null}.
     */
    @Nullable modelUserWs await(@Nullable String idUser);

    /**
     * Asks the server for the missing profiles, and waits for them when the calling thread may ({@link #await}). An
     * empty list, or profiles all known, returns at once; without an open stream or a session key, nothing can come:
     * the call does not wait for nothing.
     */
    void request(Collection<String> idUsers);

    /** Files the profile received and wakes those waiting for it; nothing when the id or the profile is missing. */
    void put(@Nullable String idUser, @Nullable modelUserWs user);

    /** Files profiles received, each under its id, and wakes those waiting; profiles without id are left out. */
    void putAll(Collection<modelUserWs> users);

    /**
     * Marks the current thread as the one that delivers the stream's events, for the time of a callback: it must never
     * wait for an answer only it can receive.
     */
    void setOnSocketThread(boolean on);

    /** Forgets every profile, and the requests under way: the session changes account. */
    void clear();

    /** The profiles in memory now (the people the client met): the serverless groups invite among them. */
    default Collection<modelUserWs> known() {
        return Collections.emptyList();
    }
}
