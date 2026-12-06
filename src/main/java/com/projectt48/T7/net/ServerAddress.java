package com.projectt48.T7.net;

import com.projectt48.T7.internal.net.ServerAddresses;
import org.jspecify.annotations.Nullable;

/**
 * The address of a HiF server the user typed (a server of their own, or the master chosen at the first start), read and
 * brought to the form T7 calls: {@code https://host[:port]/} (owner, 2026-12-06: the rules of HiF live in T7, the host
 * keeps the text and the layout).
 *
 * <p>Accepted: a host name, an IPv4 address or an IPv6 address in brackets, with or without {@code https://}, with an
 * optional port ({@code :443} is left out, it is HTTPS's), with or without a final slash. Everything else is refused
 * with its reason, for the screen to say it:
 * <ul>
 *   <li>{@code http://} and any other scheme: T7 refuses a cleartext address (the encrypted payload carries its own key,
 *       TLS protects it), and typing something else here would not get round it;</li>
 *   <li>a path, a query, a fragment: HiF's routes are at the root of the server;</li>
 *   <li>user info ({@code name@host}): it would only deceive about the host really reached.</li>
 * </ul>
 *
 * <p>Pure: no network. It does not say that the server answers, nor that the phone will accept its certificate.
 * T8 {@code settings.ServerAddress} before T7 1.16.0.
 */
public interface ServerAddress {

    /** Why an address is refused. */
    enum Problem {
        /** Nothing typed. */
        EMPTY,
        /** A scheme other than {@code https}. */
        NOT_HTTPS,
        /** A {@code name@} before the host. */
        USER_INFO,
        /** A path, a query or a fragment after the host. */
        PATH,
        /** A host that is none. */
        HOST,
        /** A port that is not a number from 1 to 65535. */
        PORT
    }

    /** The result: the address in its form, or the problem; only one of the two. */
    record Result(@Nullable String url, @Nullable Problem problem) {
        public boolean valid() {
            return url != null;
        }
    }

    /** Reads a typed address. */
    static Result check(@Nullable String input) {
        return ServerAddresses.check(input);
    }

    /** The « host[:port] » of an address already in its form, to show it without the scheme. */
    static String authority(String url) {
        return ServerAddresses.authority(url);
    }
}
