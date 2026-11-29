package com.projectt48.T7.identity;

import com.projectt48.T7.internal.identity.RuinRun;
import com.projectt48.T7.records.formerState;
import com.projectt48.T7.records.result;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.function.Function;

/**
 * The Ruin, the old master an Emergency Exodus replaced, once it answers again (HiF IDENTITY.md §5.7): the client
 * signs in there with its password, gives it the chain of the new master (it is then frozen), and does what the user
 * chose. A phone without that chain (it signed in on the Ruin, which said it is frozen) gives an empty file: the Ruin,
 * already frozen, needs nothing more.
 *
 * <ul>
 *   <li>{@link Choice#RETURN}: the Ruin signs the return and is the master again (the new one erases its master data
 *       when it learns it);</li>
 *   <li>{@link Choice#FINAL}: the Ruin gives the final copy of the account, the new master completes the profile and
 *       gives a receipt, the Ruin erases its master data;</li>
 *   <li>{@link Choice#DELETE}: the Ruin erases everything it has of the identity.</li>
 * </ul>
 *
 * <p>T8 {@code identity.FormerFlow} before phase 2 of HiF T8-VERS-T7.md.
 */
public interface RuinFlow {

    enum Choice {RETURN, FINAL, DELETE}

    enum Step {LOGIN, STATE, RETURN, COPY, RECEIPT, DELETE}

    /**
     * The Ruin is no more than a secondary (a return to the master it had replaced left it): it erased its master data,
     * nothing is left to choose there. Given as the reason of a failure at {@link Step#STATE}.
     */
    String SECONDARY = "secondary";

    /** The Ruin no longer takes a return. Given as the reason of a failure at {@link Step#RETURN}. */
    String RETURN_CLOSED = "returnClosed";

    /** The Ruin, through a session of its own (in memory, closed at the end). */
    interface Former {
        result<Boolean> login(String email, String password);

        result<formerState> freeze(List<String> identityFileOfTheNewMaster);

        result<List<String>> returnHere(String password, @Nullable String otp);

        result<List<String>> finalCopy();

        result<Boolean> finalReceipt(List<String> receipt);

        result<Boolean> deleteHere(String password, @Nullable String otp);

        void close();
    }

    /** The new master, through this phone's session. */
    interface Current {
        /** The Ark the new master gave at the last login by password, {@code null} if none. */
        @Nullable Ark kept();

        result<List<String>> takeCopy(List<String> copy);
    }

    interface Progress {
        void step(Step step);

        void failed(Step step, @Nullable String reason);

        void done(Choice choice, String former);
    }

    /** @param formers the Ruin of an address */
    static RuinFlow create(Current current, Function<String, Former> formers) {
        return new RuinRun(current, formers);
    }

    /** Runs the choice on the Ruin {@code former}; blocks. Its session is closed at the end, whatever happens. */
    void run(String former, Choice choice, String email, String password, @Nullable String otp, Progress progress);
}
