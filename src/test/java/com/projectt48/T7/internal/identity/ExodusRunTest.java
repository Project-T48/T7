package com.projectt48.T7.internal.identity;

import com.projectt48.T7.host.Journal;
import com.projectt48.T7.host.Store;
import com.projectt48.T7.identity.ExodusFlow;
import com.projectt48.T7.identity.ExodusMove;
import com.projectt48.T7.records.migrationExport;
import com.projectt48.T7.records.result;
import org.jspecify.annotations.Nullable;
import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.assertFalse;

/**
 * The six steps of an Exodus, the two servers played by the test.
 *
 * <p>T8 {@code identity.MigrationFlowTest} before phase 2 of HiF T8-VERS-T7.md.
 */
public class ExodusRunTest {

    /** Every call, in order, as "server:step". */
    private final List<String> calls = new ArrayList<>();
    private final List<String> seen = new ArrayList<>();
    private final Store store = Store.inMemory();
    private @Nullable String failAt;
    private @Nullable String failReason;
    private @Nullable String newServerAsked;
    private @Nullable String otpSent;
    private boolean accepted;
    private ExodusFlow flow;

    @Before
    public void build() {
        failAt = null;
        final ExodusFlow.OldMaster old = new ExodusFlow.OldMaster() {
            @Override
            public result<List<String>> leaveIdentity() {
                return answer("A:identity", List.of("bi.r.th"));
            }

            @Override
            public result<migrationExport> leave(List<String> token, String password, @Nullable String otp) {
                assertEquals(List.of("to.k.en"), token);
                assertEquals("ancien12", password);
                otpSent = otp;
                return answer("A:token", new migrationExport(List.of("ex.p.ort"), "K7Q2M9XA"));
            }

            @Override
            public result<List<String>> depart(List<String> receipt) {
                assertEquals(List.of("re.ce.ipt"), receipt);
                return answer("A:receipt", List.of("mo.v.e"));
            }

            @Override
            public result<List<String>> departed(List<String> receipt) {
                assertEquals(List.of("re.ce.ipt"), receipt);
                return answer("A:moved", List.of("mo.v.e"));
            }
        };
        flow = ExodusFlow.create(old, url -> {
            newServerAsked = url;
            return new ExodusFlow.NewServer() {
                @Override
                public result<List<String>> arrive(List<String> identityFile, boolean acceptExclusion) {
                    accepted = acceptExclusion;
                    assertEquals(List.of("bi.r.th"), identityFile);
                    return answer("B:identity", List.of("to.k.en"));
                }

                @Override
                public result<List<String>> receive(List<String> export, String code, String password) {
                    assertEquals(List.of("ex.p.ort"), export);
                    // the code shown by the old master is carried by the client itself
                    assertEquals("K7Q2M9XA", code);
                    assertEquals("nouveau12", password);
                    return answer("B:export", List.of("re.ce.ipt"));
                }

                @Override
                public result<String> complete(List<String> move) {
                    assertEquals(List.of("mo.v.e"), move);
                    return answer("B:move", "hif1abc");
                }
            };
        }, store, Journal.SILENT);
    }

    /** More calls that fail, with {@link #failReason}. */
    private final java.util.Set<String> failing = new java.util.HashSet<>();

    private <T> result<T> answer(String call, T value) {
        calls.add(call);
        return call.equals(failAt) || failing.contains(call) ? result.failure(failReason) : result.success(value);
    }

    private final ExodusFlow.Progress progress = new ExodusFlow.Progress() {
        @Override
        public void step(ExodusFlow.Step step) {
            seen.add(step.name());
        }

        @Override
        public void failed(ExodusFlow.Step step, @Nullable String reason) {
            seen.add("failed " + step + " " + reason);
        }

        @Override
        public void done(String server) {
            seen.add("done " + server);
        }
    };

    /** The move as the store keeps it, {@code null} for none. */
    private @Nullable String kept() {
        return store.read(ExodusFlow.STORE_KEY);
    }

    @Test
    public void theSixStepsRunInOrderAndTheNewServerBecomesTheMaster() {
        flow.run("https://b.hif.test/", "ancien12", "nouveau12", progress);
        assertEquals(Arrays.asList("A:identity", "B:identity", "A:token", "B:export", "A:receipt", "B:move"), calls);
        assertEquals(Arrays.asList("IDENTITY", "TOKEN", "EXPORT", "RECEIPT", "MOVE", "COMPLETE",
                "done https://b.hif.test/"), seen);
        assertEquals("https://b.hif.test/", newServerAsked);
        assertNull(kept());
    }

    @Test
    public void anExclusionOnTheNewServerStopsAtStepTwoUntilTheAccountAgrees() {
        failAt = "B:identity";
        failReason = "excluded:1798761600000";
        flow.run("https://b.hif.test/", "ancien12", "nouveau12", progress);
        assertEquals("nothing left the old master", Arrays.asList("A:identity", "B:identity"), calls);
        assertEquals("failed TOKEN excluded:1798761600000", seen.get(seen.size() - 1));
        assertFalse(accepted);

        failAt = null;
        flow.run("https://b.hif.test/", "ancien12", null, "nouveau12", true, progress);
        assertTrue(accepted);
        assertEquals("done https://b.hif.test/", seen.get(seen.size() - 1));
    }

    @Test
    public void theSecondFactorCodeGoesToTheOldMaster() {
        flow.run("https://b.hif.test/", "ancien12", "123456", "nouveau12", progress);
        assertEquals("123456", otpSent);
        assertEquals("done https://b.hif.test/", seen.get(seen.size() - 1));
    }

    @Test
    public void aMoveWhoseAnswerWasLostIsAskedAgainWithTheReceipt() {
        failAt = "A:receipt";
        failReason = "network";
        flow.run("https://b.hif.test/", "ancien12", "nouveau12", progress);
        assertEquals(Arrays.asList("A:identity", "B:identity", "A:token", "B:export", "A:receipt", "A:moved",
                "B:move"), calls);
        assertEquals("done https://b.hif.test/", seen.get(seen.size() - 1));
    }

    @Test
    public void aReceiptWhoseStepFiveGotNoAnswerIsKeptAndOnlyThatStepIsAskedAgain() {
        failing.add("A:receipt");
        failing.add("A:moved");
        failReason = "network";
        flow.run("https://b.hif.test/", "ancien12", "nouveau12", progress);
        assertEquals("failed MOVE network", seen.get(seen.size() - 1));
        assertNull("no move yet", flow.pending());
        assertNotNull("the receipt is kept", kept());

        // the next attempt, even with another address typed, asks step 5 again with that receipt, for its server
        calls.clear();
        seen.clear();
        failing.clear();
        flow.run("https://c.hif.test/", "", "", progress);
        assertEquals(Arrays.asList("A:receipt", "B:move"), calls);
        assertEquals("https://b.hif.test/", newServerAsked);
        assertEquals(Arrays.asList("MOVE", "COMPLETE", "done https://b.hif.test/"), seen);
        assertNull(kept());
    }

    @Test
    public void aKeptReceiptIsResumedWithoutTheForm() {
        // the phone switched off after step 4: at the next start the host resumes, no password asked again
        failing.add("A:receipt");
        failing.add("A:moved");
        failReason = "network";
        flow.run("https://b.hif.test/", "ancien12", "nouveau12", progress);
        assertEquals("https://b.hif.test/", flow.keptServer());

        calls.clear();
        seen.clear();
        failing.clear();
        assertTrue(flow.resume(progress));
        assertEquals(Arrays.asList("A:receipt", "B:move"), calls);
        assertEquals(Arrays.asList("MOVE", "COMPLETE", "done https://b.hif.test/"), seen);
        assertNull(flow.keptServer());
        seen.clear();
        assertFalse("nothing kept any more", flow.resume(progress));
        assertTrue(seen.isEmpty());
    }

    @Test
    public void aReceiptTheOldMasterNeverSignedForIsDropped() {
        failing.add("A:receipt");
        failing.add("A:moved");
        failReason = "none";
        flow.run("https://b.hif.test/", "ancien12", "nouveau12", progress);
        assertEquals("failed MOVE none", seen.get(seen.size() - 1));
        assertNull("the next attempt starts again from step 1", kept());
    }

    @Test
    public void onlyTheOldMastersOwnRefusalsAreFinal() {
        assertTrue(ExodusRun.refusedForGood("none"));
        assertTrue(ExodusRun.refusedForGood("expired"));
        assertTrue(ExodusRun.refusedForGood("documentRefused:SIGNATURE"));
        assertFalse(ExodusRun.refusedForGood("identity"));
        assertFalse(ExodusRun.refusedForGood("network"));
        assertFalse(ExodusRun.refusedForGood(null));
    }

    @Test
    public void aFailureBeforeTheMoveKeepsNothingAndStops() {
        failAt = "A:token";
        failReason = "password";
        flow.run("https://b.hif.test/", "ancien12", "nouveau12", progress);
        assertEquals(Arrays.asList("A:identity", "B:identity", "A:token"), calls);
        assertEquals("failed EXPORT password", seen.get(seen.size() - 1));
        assertNull(kept());
        assertNull(flow.pending());
    }

    @Test
    public void aMoveTheNewServerDidNotTakeIsKeptAndOnlyTheLastStepIsTriedAgain() {
        failAt = "B:move";
        failReason = "network";
        flow.run("https://b.hif.test/", "ancien12", "nouveau12", progress);
        final ExodusMove pending = flow.pending();
        assertNotNull(pending);
        assertEquals("https://b.hif.test/", pending.server());
        assertEquals("failed COMPLETE network", seen.get(seen.size() - 1));

        // the next attempt, even with another address typed, carries the kept move to its own server only
        calls.clear();
        seen.clear();
        failAt = null;
        flow.run("https://c.hif.test/", "", "", progress);
        assertEquals(Arrays.asList("B:move"), calls);
        assertEquals("https://b.hif.test/", newServerAsked);
        assertEquals(Arrays.asList("COMPLETE", "done https://b.hif.test/"), seen);
        assertNull(kept());
    }

    @Test
    public void finishCarriesAKeptMoveAlone() {
        store.write(ExodusFlow.STORE_KEY, "{\"server\":\"https://b.hif.test/\",\"documents\":[\"mo.v.e\"]}");
        final ExodusMove pending = flow.pending();
        assertNotNull(pending);
        flow.finish(pending, progress);
        assertEquals(Arrays.asList("B:move"), calls);
        assertNull(kept());
    }

    @Test
    public void anIncompleteKeptMoveIsNotOne() {
        store.write(ExodusFlow.STORE_KEY, "{\"server\":\"https://b.hif.test/\",\"documents\":[]}");
        assertNull(flow.pending());
        store.write(ExodusFlow.STORE_KEY, "{\"documents\":[\"mo.v.e\"]}");
        assertNull(flow.pending());
        store.write(ExodusFlow.STORE_KEY, "not json");
        assertNull(flow.pending());
    }

    @Test
    public void theKeptMoveKeepsTheFieldNamesOfBefore() {
        failAt = "B:move";
        failReason = "network";
        flow.run("https://b.hif.test/", "ancien12", "nouveau12", progress);
        // T8's PendingMove, read by the files T8 already kept (phase 2 changes no file)
        assertEquals("{\"server\":\"https://b.hif.test/\",\"documents\":[\"mo.v.e\"]}", kept());
    }
}
