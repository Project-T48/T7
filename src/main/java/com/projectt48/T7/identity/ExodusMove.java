package com.projectt48.T7.identity;

import java.util.List;

/**
 * The move the old master signed (step 5 of an Exodus), kept until the new server accepts it (step 6). The old master
 * has let the account go and closed its sessions: without this the account would be left between two Temples. A
 * public link of the identity's chain (secondaries receive it in every entry), so the host keeps it in a device file
 * that survives the logout, not with the account's secrets.
 *
 * <p>T8 {@code identity.PendingMove} before phase 2 of HiF T8-VERS-T7.md.
 *
 * @param server    the new server's address (its base URL, as the host calls it)
 * @param documents the signed move
 */
public record ExodusMove(String server, List<String> documents) {

    public ExodusMove {
        documents = List.copyOf(documents);
    }
}
