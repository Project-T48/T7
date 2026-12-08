package com.projectt48.T7.internal.identity;

import com.projectt48.T7.identity.Ark;
import com.projectt48.T7.identity.RuinFlow;
import com.projectt48.T7.records.formerState;
import com.projectt48.T7.records.identityHeld;
import com.projectt48.T7.records.result;
import org.jspecify.annotations.Nullable;
import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * The choices on a Ruin, both servers played by the test.
 *
 * <p>T8 {@code identity.FormerFlowTest} before phase 2 of HiF T8-VERS-T7.md.
 */
public class RuinRunTest {

    private static final String OLD = "https://a.hif.test";

    private final List<String> calls = new ArrayList<>();
    private @Nullable Ark kept;
    private @Nullable List<String> frozenWith;
    private formerState state;
    private @Nullable String failAt;
    private @Nullable String failReason;
    private boolean closed;
    private RuinFlow flow;

    private @Nullable String failedStep;
    private @Nullable String failedReason;
    private RuinFlow.@Nullable Choice done;

    @Before
    public void build() {
        kept = Ark.of(new identityHeld("hif1abc", 2, "ca.r.d", null, List.of("bi.r.th", "em.er.gency"), List.of()),
                "https://c.hif.test");
        state = new formerState("frozen", 2, true);
        failAt = null;
        closed = false;
        flow = RuinFlow.create(new RuinFlow.Current() {
            @Override
            public @Nullable Ark kept() {
                return kept;
            }

            @Override
            public result<List<String>> takeCopy(List<String> copy) {
                assertEquals(List.of("fi.n.al"), copy);
                return answer("C:copy", List.of("re.ce.ipt"));
            }
        }, url -> {
            assertEquals(OLD, url);
            return new RuinFlow.Former() {
                @Override
                public result<Boolean> login(String email, String password) {
                    return answer("A:login", Boolean.TRUE);
                }

                @Override
                public result<formerState> freeze(List<String> file) {
                    frozenWith = file;
                    return answer("A:state", state);
                }

                @Override
                public result<List<String>> returnHere(String password, @Nullable String otp) {
                    assertEquals("123456", otp);
                    return answer("A:return", List.of("re.t.urn"));
                }

                @Override
                public result<List<String>> finalCopy() {
                    return answer("A:final", List.of("fi.n.al"));
                }

                @Override
                public result<Boolean> finalReceipt(List<String> receipt) {
                    assertEquals(List.of("re.ce.ipt"), receipt);
                    return answer("A:receipt", Boolean.TRUE);
                }

                @Override
                public result<Boolean> deleteHere(String password, @Nullable String otp) {
                    return answer("A:delete", Boolean.TRUE);
                }

                @Override
                public void close() {
                    closed = true;
                }
            };
        });
    }

    private <T> result<T> answer(String call, T value) {
        calls.add(call);
        return call.equals(failAt) ? result.failure(failReason) : result.success(value);
    }

    private void run(RuinFlow.Choice choice) {
        flow.run(OLD, choice, "ana@hif.test", "ancien-mot-de-passe", "123456", new RuinFlow.Progress() {
            @Override
            public void step(RuinFlow.Step step) {
            }

            @Override
            public void failed(RuinFlow.Step step, @Nullable String reason) {
                failedStep = step.name();
                failedReason = reason;
            }

            @Override
            public void done(RuinFlow.Choice choice, String former) {
                done = choice;
            }
        });
    }

    @Test
    public void theReturnIsSignedByTheRuin() {
        run(RuinFlow.Choice.RETURN);
        assertEquals(List.of("A:login", "A:state", "A:return"), calls);
        assertEquals(List.of("bi.r.th", "em.er.gency", "ca.r.d"), frozenWith);
        assertEquals(RuinFlow.Choice.RETURN, done);
        assertTrue(closed);
    }

    @Test
    public void theFinalCopyGoesToTheNewMasterThenItsReceiptBack() {
        run(RuinFlow.Choice.FINAL);
        assertEquals(List.of("A:login", "A:state", "A:final", "C:copy", "A:receipt"), calls);
        assertEquals(RuinFlow.Choice.FINAL, done);
        assertTrue(closed);
    }

    @Test
    public void theDeletionAsksTheRuinOnly() {
        run(RuinFlow.Choice.DELETE);
        assertEquals(List.of("A:login", "A:state", "A:delete"), calls);
        assertEquals(RuinFlow.Choice.DELETE, done);
    }

    @Test
    public void aClosedReturnIsNotAsked() {
        state = new formerState("frozen", 3, false);
        run(RuinFlow.Choice.RETURN);
        assertEquals(List.of("A:login", "A:state"), calls);
        assertEquals("RETURN", failedStep);
        assertEquals(RuinFlow.RETURN_CLOSED, failedReason);
        assertEquals("returnClosed", failedReason);
        assertNull(done);
        assertTrue(closed);
    }

    @Test
    public void aReturnAlreadySignedEndsWithoutSigningAgain() {
        // the answer of an earlier return lost on the way: the old master says it is the master (review 2026-12-08)
        state = new formerState(RuinRun.MASTER, 4, false);
        run(RuinFlow.Choice.RETURN);
        assertEquals(List.of("A:login", "A:state"), calls);
        assertNull(failedStep);
        assertEquals(RuinFlow.Choice.RETURN, done);
        assertTrue(closed);
    }

    @Test
    public void aSecondaryHasNothingLeftToChoose() {
        state = new formerState(RuinFlow.SECONDARY, 3, false);
        run(RuinFlow.Choice.DELETE);
        assertEquals(List.of("A:login", "A:state"), calls);
        assertEquals("STATE", failedStep);
        assertEquals(RuinFlow.SECONDARY, failedReason);
        assertNull(done);
    }

    @Test
    public void aPhoneWithoutTheNewChainGivesAnEmptyFile() {
        // signed in on the Ruin, which said it is frozen: nothing kept of the new master
        kept = null;
        run(RuinFlow.Choice.DELETE);
        assertEquals(List.of(), frozenWith);
        assertEquals(RuinFlow.Choice.DELETE, done);
    }

    @Test
    public void aRefusedLoginClosesTheSession() {
        failAt = "A:login";
        failReason = "invalid";
        run(RuinFlow.Choice.RETURN);
        assertEquals(List.of("A:login"), calls);
        assertEquals("LOGIN", failedStep);
        assertEquals("invalid", failedReason);
        assertTrue(closed);
    }
}
