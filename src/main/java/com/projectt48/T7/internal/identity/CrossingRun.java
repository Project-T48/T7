package com.projectt48.T7.internal.identity;

import com.projectt48.T7.identity.CrossingFlow;
import com.projectt48.T7.records.identityEntry;
import com.projectt48.T7.records.identityHeld;
import com.projectt48.T7.records.result;
import com.projectt48.T7.records.serverCard;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.function.Function;

import static com.projectt48.T7.internal.identity.Answers.reason;
import static com.projectt48.T7.internal.identity.Answers.succeeded;

/** The {@link CrossingFlow}. */
public final class CrossingRun implements CrossingFlow {

    private final Master master;
    private final Function<String, Secondary> servers;
    private final Function<String, @Nullable String> authority;

    public CrossingRun(Master master, Function<String, Secondary> servers,
                       Function<String, @Nullable String> authority) {
        this.master = master;
        this.servers = servers;
        this.authority = authority;
    }

    @Override
    public void run(String server, Progress progress) {
        progress.step(Step.CHECK);
        final result<identityHeld> held = master.held();
        if (!succeeded(held)) {
            progress.failed(Step.CHECK, reason(held));
            return;
        }

        progress.step(Step.CARD);
        final Secondary secondary = servers.apply(server);
        final result<serverCard> card = secondary.card();
        if (!succeeded(card)) {
            progress.failed(Step.CARD, reason(card));
            return;
        }
        final @Nullable String origin = card.value().origin();
        if (origin == null || origin.isBlank()) {
            progress.failed(Step.CARD, NO_ORIGIN);
            return;
        }
        if (!card.value().hasKey()) {
            progress.failed(Step.CARD, NO_KEY);
            return;
        }
        // the address the other server gives itself: the ticket names it, and it refuses any other
        if (sameServer(origin, master.address()) || sameServer(server, master.address())) {
            progress.failed(Step.CARD, SELF);
            return;
        }

        progress.step(Step.TICKET);
        final result<List<String>> bundle = master.ticket(origin, card.value().major());
        if (!succeeded(bundle)) {
            progress.failed(Step.TICKET, reason(bundle));
            return;
        }

        progress.step(Step.ENTER);
        final result<identityEntry> entry = secondary.enter(bundle.value());
        if (!succeeded(entry)) {
            progress.failed(Step.ENTER, reason(entry));
            return;
        }

        progress.step(Step.READ);
        final result<Double> points = secondary.points(entry.value().idUser());
        final @Nullable Double read = succeeded(points) ? points.value() : null;

        // nothing stays open: the session there ends with the visit
        progress.step(Step.CLOSE);
        secondary.close();

        progress.done(new Visit(origin, card.value().fingerprint(), entry.value(), read));
    }

    private boolean sameServer(String a, String b) {
        final @Nullable String first = authority.apply(a);
        return first != null && !first.isEmpty() && first.equalsIgnoreCase(authority.apply(b));
    }
}
