package com.projectt48.T7.internal.identity;

import com.projectt48.T7.identity.Ark;
import com.projectt48.T7.identity.RuinFlow;
import com.projectt48.T7.records.formerState;
import com.projectt48.T7.records.result;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.function.Function;

import static com.projectt48.T7.internal.identity.Answers.reason;
import static com.projectt48.T7.internal.identity.Answers.succeeded;

/** The {@link RuinFlow}. */
public final class RuinRun implements RuinFlow {

    /** HiF's state of an identity it is the master of. */
    static final String MASTER = "master";

    private final Current current;
    private final Function<String, Former> formers;

    public RuinRun(Current current, Function<String, Former> formers) {
        this.current = current;
        this.formers = formers;
    }

    @Override
    public void run(String former, Choice choice, String email, String password, @Nullable String otp,
                    Progress progress) {
        final @Nullable Ark kept = current.kept();
        final List<String> file = kept != null && ArkRules.complete(kept) ? ArkRules.file(kept) : List.of();
        final Former old = formers.apply(former);
        try {
            progress.step(Step.LOGIN);
            final result<Boolean> login = old.login(email, password);
            if (!succeeded(login)) {
                progress.failed(Step.LOGIN, reason(login));
                return;
            }
            progress.step(Step.STATE);
            final result<formerState> state = old.freeze(file);
            if (!succeeded(state)) {
                progress.failed(Step.STATE, reason(state));
                return;
            }
            if (SECONDARY.equals(state.value().state())) {
                progress.failed(Step.STATE, SECONDARY);
                return;
            }
            // the return already signed by an earlier attempt whose answer was lost: the old master is the master
            // again (HiF answers so when the phone still holds the emergency chain; review of 2026-12-08)
            if (choice == Choice.RETURN && MASTER.equals(state.value().state())) {
                progress.done(choice, former);
                return;
            }
            if (!chosen(old, choice, state.value(), password, otp, progress)) return;
            progress.done(choice, former);
        } finally {
            old.close();
        }
    }

    /** Does what the user chose; false after a failure, already given to {@code progress}. */
    private boolean chosen(Former old, Choice choice, formerState state, String password, @Nullable String otp,
                           Progress progress) {
        switch (choice) {
            case RETURN -> {
                progress.step(Step.RETURN);
                if (!state.canReturn()) {
                    progress.failed(Step.RETURN, RETURN_CLOSED);
                    return false;
                }
                final result<List<String>> back = old.returnHere(password, otp);
                if (!succeeded(back)) {
                    progress.failed(Step.RETURN, reason(back));
                    return false;
                }
            }
            case FINAL -> {
                progress.step(Step.COPY);
                final result<List<String>> copy = old.finalCopy();
                if (!succeeded(copy)) {
                    progress.failed(Step.COPY, reason(copy));
                    return false;
                }
                final result<List<String>> receipt = current.takeCopy(copy.value());
                if (!succeeded(receipt)) {
                    progress.failed(Step.COPY, reason(receipt));
                    return false;
                }
                progress.step(Step.RECEIPT);
                final result<Boolean> erased = old.finalReceipt(receipt.value());
                if (!succeeded(erased)) {
                    progress.failed(Step.RECEIPT, reason(erased));
                    return false;
                }
            }
            case DELETE -> {
                progress.step(Step.DELETE);
                final result<Boolean> deleted = old.deleteHere(password, otp);
                if (!succeeded(deleted)) {
                    progress.failed(Step.DELETE, reason(deleted));
                    return false;
                }
            }
        }
        return true;
    }
}
