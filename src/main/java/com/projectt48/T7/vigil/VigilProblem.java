package com.projectt48.T7.vigil;

import com.projectt48.T7.internal.vigil.VigilReasons;
import org.jspecify.annotations.Nullable;

/**
 * What a reason given by HiF or T7 about a Vigil means, as a code the host turns into words (HiF T8-VERS-T7.md, phase
 * 9; the switch of T8's {@code MeshTexts.problem} before).
 */
public enum VigilProblem {
    /** The account's circle does not allow complex contents. */
    COMPLEX,
    /** Not enough points. */
    POINTS,
    /** The account's status does not allow it. */
    STATUS,
    /** The account is in the 13th circle. */
    CIRCLE13,
    /** A document too old. */
    STALE,
    /** The account was removed from the Vigil. */
    REMOVED,
    /** The Vigil was closed or deleted. */
    CLOSED,
    /** The creator cancelled the invitation before an answer (2026-12-07). */
    CANCELLED,
    /** The account already has a Vigil. */
    EXISTS,
    /** One Vigil per account. */
    ONE,
    /** The device certificate was revoked. */
    REVOKED,
    /** The member limit is reached. */
    LIMIT,
    /** The level rule refuses the member. */
    LEVEL,
    /** The relay could not be reached. */
    RELAY,
    /** The HiF's administration switched the ephemeral groups off (HiF beta-106). */
    DISABLED,
    /** The HiF's relay port is not open or not available (HiF beta-106): its administration must open it. */
    PORT,
    /** A link with a member closed before it opened: the relay or the network could not be reached. */
    LINK,
    /** The direct asked could not be made with a member, and the relay is not allowed (2026-12-08). */
    DIRECT_FAILED,
    /** The member only accepts the direct; this device only the relay (2026-12-08). */
    DIRECT_ONLY,
    /** The member only accepts the relay; this device the direct without the relay (2026-12-08). */
    RELAY_ONLY,
    /** No WebRTC engine on this device: the links fail, the rest works. */
    WEBRTC,
    /** The stream or the network is down. */
    NETWORK,
    /** Anything else: the host shows the reason as it came. */
    OTHER;

    /** The code of a reason; {@link #OTHER} for an unknown one or none. */
    public static VigilProblem of(@Nullable String reason) {
        return VigilReasons.of(reason);
    }
}
