package com.projectt48.T7.internal.vigil;

import com.projectt48.T7.vigil.VigilProblem;
import org.jspecify.annotations.Nullable;

import java.util.Map;

/** The reasons of HiF and T7 about a Vigil, by code (the switch of T8's {@code MeshTexts.problem} before phase 9). */
public final class VigilReasons {

    private static final Map<String, VigilProblem> CODES = Map.ofEntries(
            Map.entry("complex", VigilProblem.COMPLEX),
            Map.entry("points", VigilProblem.POINTS),
            Map.entry("status", VigilProblem.STATUS),
            Map.entry("circle13", VigilProblem.CIRCLE13),
            Map.entry("stale", VigilProblem.STALE),
            Map.entry("removed", VigilProblem.REMOVED),
            Map.entry("closed", VigilProblem.CLOSED),
            Map.entry("cancelled", VigilProblem.CANCELLED),
            Map.entry("deleted", VigilProblem.CLOSED),
            Map.entry("exists", VigilProblem.EXISTS),
            Map.entry("one", VigilProblem.ONE),
            Map.entry("revoked", VigilProblem.REVOKED),
            Map.entry("limit", VigilProblem.LIMIT),
            Map.entry("level", VigilProblem.LEVEL),
            Map.entry("relay", VigilProblem.RELAY),
            // HiF beta-106: switched off by the administration, or the relay port not open or not available
            Map.entry("disabled", VigilProblem.DISABLED),
            Map.entry("port", VigilProblem.PORT),
            // a link closed before it opened: the ICE checks failed (relay or network unreachable)
            Map.entry("link", VigilProblem.LINK),
            // the path asked by each phone (2026-12-08): the direct failed with no relay allowed, or nothing fits
            Map.entry("direct", VigilProblem.DIRECT_FAILED),
            Map.entry("direct-only", VigilProblem.DIRECT_ONLY),
            Map.entry("relay-only", VigilProblem.RELAY_ONLY),
            // what an engine reports when this device has no WebRTC (T8 MeshEngines.NO_ENGINE)
            Map.entry("webrtc", VigilProblem.WEBRTC),
            Map.entry("stream", VigilProblem.NETWORK),
            Map.entry("network", VigilProblem.NETWORK));

    private VigilReasons() {
    }

    public static VigilProblem of(@Nullable String reason) {
        if (reason == null) return VigilProblem.OTHER;
        return CODES.getOrDefault(reason, VigilProblem.OTHER);
    }
}
