package com.projectt48.T7.vigil;

import com.projectt48.T6.model.mesh.modelMeshCharter;
import com.projectt48.T6.model.mesh.modelMeshMessage;
import com.projectt48.T7.part.meshNetwork;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * The Vigils of the account signed in, running on one server (HiF SANS-SERVEUR.md; T8 {@code MeshHost}'s instance
 * before phase 9 of HiF T8-VERS-T7.md): what the screens read.
 */
public interface Vigil {

    /** The account. */
    String me();

    /** The server the Vigil lives on: {@code ""} for the main server. */
    String server();

    /** The network of T7, for the calls that reach HiF (create, invite…); {@code null} when it did not start. */
    @Nullable meshNetwork network();

    List<modelMeshCharter> groups();

    List<modelMeshCharter> invitations();

    @Nullable modelMeshCharter group(String id);

    /** The texts of a Vigil, oldest first. */
    List<modelMeshMessage> texts(String group);

    /** The name the creator gave, or {@code null}. */
    @Nullable String name(String group);

    /** Is the link to this member open? */
    boolean linked(String group, String member);

    /**
     * Why the link to this member is not open, as a reason of {@link VigilProblem} (2026-12-08: « direct-only »,
     * « relay-only », « direct », « link », « relay »); {@code null} when it is open or nothing was said.
     */
    default @Nullable String trouble(String group, String member) {
        return null;
    }

    /**
     * The path the open link with this member took (2026-12-08): {@code "direct"} or {@code "relay"}
     * ({@code rtcEngine.ROUTE_*}); {@code null} when it is not open or the engine cannot tell.
     */
    default @Nullable String route(String group, String member) {
        return null;
    }

    /**
     * The people invited to a held Vigil who are not in yet, kept apart from its members (owner, 2026-12-07: « en
     * attente à part »); their place is kept in the limit.
     */
    default List<String> pending(String group) {
        return new java.util.ArrayList<>();
    }

    /** When this person was invited, from this device since it started; 0 when not known or not pending. */
    default long pendingSince(String group, String account) {
        return 0;
    }

    /** When the invitation of this account to {@code group} stops waiting; 0 when there is none. */
    default long invitationExpiresAt(String group) {
        return 0;
    }

    /** The last problem reported, once: the screen shows it and it is gone. */
    @Nullable String takeProblem();
}
