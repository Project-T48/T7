package com.projectt48.T7.records;

import com.projectt48.T6.enums.enumGroupContent;

import java.util.Set;

/**
 * What a HiF offers, read on its card (route {@code selectHiF}): the contents it switched off for everyone (HiF beta-32)
 * and the state of its ephemeral groups (HiF beta-106, owner 2026-12-07).
 *
 * @param disabled  the kinds switched off; {@code location} is the map and everything placed on it
 * @param meshState {@link #MESH_ON}, or why a new ephemeral group or member is refused now: {@code disabled}
 *                  (switched off by the administration: the host hides them), {@code port} (the relay port is not open
 *                  or not available), {@code relay} (the phones cannot reach the relay). A HiF older than beta-106
 *                  says nothing: {@link #MESH_ON}, HiF refuses anyway
 */
public record instanceContents(Set<enumGroupContent> disabled, String meshState) {

    public static final String MESH_ON = "on";

    public instanceContents {
        disabled = disabled == null ? Set.of() : Set.copyOf(disabled);
        if (meshState == null || meshState.isBlank()) meshState = MESH_ON;
    }

    /** Does the HiF offer the ephemeral groups at all (not switched off by its administration)? */
    public boolean meshOffered() {
        return !"disabled".equals(meshState);
    }
}
