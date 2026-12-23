package com.projectt48.T7.internal.identity;

import com.projectt48.T7.api.origin;

import com.projectt48.T7.identity.Ark;
import com.projectt48.T7.identity.EmergencyExodusFlow;
import com.projectt48.T7.records.emergencyOffer;
import com.projectt48.T7.records.result;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.function.Function;

import static com.projectt48.T7.internal.identity.Answers.reason;
import static com.projectt48.T7.internal.identity.Answers.succeeded;

/** The {@link EmergencyExodusFlow}. */
public final class EmergencyExodusRun implements EmergencyExodusFlow {

    private final Keeper keeper;
    private final Function<String, NewServer> servers;

    public EmergencyExodusRun(Keeper keeper, Function<String, NewServer> servers) {
        this.keeper = keeper;
        this.servers = servers;
    }

    @Override
    public boolean possible() {
        return ArkRules.complete(keeper.kept());
    }

    @Override
    public void run(String server, String email, String password, @Nullable String name, Progress progress) {
        run(server, email, password, name, false, progress);
    }

    @Override
    public void run(String server, String email, String password, @Nullable String name, boolean acceptExclusion,
                    Progress progress) {
        final @Nullable Ark kept = keeper.kept();
        if (kept == null || !ArkRules.complete(kept)) {
            progress.failed(Step.OFFER, NO_KEPT);
            return;
        }
        final List<String> file = ArkRules.file(kept);
        final NewServer target = servers.apply(server);
        progress.step(Step.OFFER);
        final result<emergencyOffer> offer = target.offer(file, acceptExclusion);
        if (!succeeded(offer)) {
            if (tookOver(server, kept, reason(offer), progress)) return;
            progress.failed(Step.OFFER, reason(offer));
            return;
        }
        progress.step(Step.EMERGENCY);
        final result<List<String>> answer = target.emergency(file, offer.value(), keeper.device(), kept.copy(), email,
                password, name);
        if (!succeeded(answer)) {
            if (tookOver(server, kept, reason(answer), progress)) return;
            progress.failed(Step.EMERGENCY, reason(answer));
            return;
        }
        keeper.former(kept.master());
        progress.done(server);
    }

    /**
     * The server says it is the master already: an earlier attempt went through and its answer was lost on the way (or
     * another device of the account did it). Unless it is the master the Ark came from (then the user aimed at the old
     * master itself), it took over: the Ruin is remembered as after a success, so that its choices are offered when it
     * answers again (review of 2026-12-08).
     */
    private boolean tookOver(String server, Ark kept, @Nullable String reason, Progress progress) {
        if (!SELF_MASTER.equals(reason) || kept.master() == null || origin.same(server, kept.master())) return false;
        keeper.former(kept.master());
        progress.done(server);
        return true;
    }

    /** HiF's answer when it is already the identity's master. */
    static final String SELF_MASTER = "selfMaster";
}
