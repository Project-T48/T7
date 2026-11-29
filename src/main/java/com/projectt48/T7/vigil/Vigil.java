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

    /** The last problem reported, once: the screen shows it and it is gone. */
    @Nullable String takeProblem();
}
