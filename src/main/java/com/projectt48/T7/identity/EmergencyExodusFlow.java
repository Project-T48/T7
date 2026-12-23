package com.projectt48.T7.identity;

import com.projectt48.T7.internal.identity.EmergencyExodusRun;
import com.projectt48.T7.part.meshDocument;
import com.projectt48.T7.records.emergencyOffer;
import com.projectt48.T7.records.result;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.function.Function;

/**
 * The Emergency Exodus carried by the client (HiF IDENTITY.md §5.7; owner, 2026-11-22: « clé d'appareil dans la
 * fiche »): the master cannot be reached, the device of this installation, listed by the last card the master gave,
 * consents to another server, which becomes the master.
 *
 * <ol>
 *   <li>{@link Step#OFFER}: the new server checks the identity file of the {@link Ark} and gives what the device signs
 *       (its address and key);</li>
 *   <li>{@link Step#EMERGENCY}: the device consents, the account is created there with the copy of the account, the
 *       new server signs the emergency link and is the master.</li>
 * </ol>
 * What changed on the old master since the copy is lost, as are the points earned there. The old master, now a Ruin,
 * is remembered: when it answers again, the client offers the return, the final copy or the deletion
 * ({@link RuinFlow}).
 *
 * <p>T8 {@code identity.EmergencyFlow} before phase 2 of HiF T8-VERS-T7.md.
 */
public interface EmergencyExodusFlow {

    enum Step {OFFER, EMERGENCY}

    /** No Ark kept: the master never gave one on this phone (or the account signed out since). */
    String NO_KEPT = "noKept";

    /** What the phone keeps. */
    interface Keeper {
        /** The Ark kept at the last login by password, {@code null} if none. */
        @Nullable Ark kept();

        /** The device key of this installation, the one registered in the card ({@link DeviceKey}). */
        meshDocument.key device();

        /** Remembers the Ruin, to offer its choices when it answers again. */
        void former(String server);
    }

    /** The server that will be the master, without session. */
    interface NewServer {
        /** @param acceptExclusion as for {@code identity.emergencyOffer} */
        result<emergencyOffer> offer(List<String> kept, boolean acceptExclusion);

        result<List<String>> emergency(List<String> kept, emergencyOffer offer, meshDocument.key device,
                                       @Nullable String copy, String email, String password, @Nullable String name);
    }

    interface Progress {
        void step(Step step);

        void failed(Step step, @Nullable String reason);

        /** {@code server} is now the account's master. */
        void done(String server);
    }

    static EmergencyExodusFlow create(Keeper keeper, Function<String, NewServer> servers) {
        return new EmergencyExodusRun(keeper, servers);
    }

    /** Is an Emergency Exodus possible from this phone (an Ark kept)? */
    boolean possible();

    /** Runs the Emergency Exodus towards {@code server}; blocks. */
    void run(String server, String email, String password, @Nullable String name, Progress progress);

    /**
     * The same, for an account of the 13th circle that agreed to be excluded by that server until the end of its tier:
     * without that agreement the offer fails with {@code identity.EXCLUDED}.
     */
    void run(String server, String email, String password, @Nullable String name, boolean acceptExclusion, Progress progress);
}
