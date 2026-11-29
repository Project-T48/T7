package com.projectt48.T7.internal.identity;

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
        final @Nullable Ark kept = keeper.kept();
        if (kept == null || !ArkRules.complete(kept)) {
            progress.failed(Step.OFFER, NO_KEPT);
            return;
        }
        final List<String> file = ArkRules.file(kept);
        final NewServer target = servers.apply(server);
        progress.step(Step.OFFER);
        final result<emergencyOffer> offer = target.offer(file);
        if (!succeeded(offer)) {
            progress.failed(Step.OFFER, reason(offer));
            return;
        }
        progress.step(Step.EMERGENCY);
        final result<List<String>> answer = target.emergency(file, offer.value(), keeper.device(), kept.copy(), email,
                password, name);
        if (!succeeded(answer)) {
            progress.failed(Step.EMERGENCY, reason(answer));
            return;
        }
        keeper.former(kept.master());
        progress.done(server);
    }
}
