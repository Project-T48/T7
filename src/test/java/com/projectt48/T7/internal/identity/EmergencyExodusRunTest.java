package com.projectt48.T7.internal.identity;

import com.projectt48.T7.identity.Ark;
import com.projectt48.T7.identity.EmergencyExodusFlow;
import com.projectt48.T7.part.meshDocument;
import com.projectt48.T7.records.emergencyOffer;
import com.projectt48.T7.records.identityHeld;
import com.projectt48.T7.records.result;
import org.jspecify.annotations.Nullable;
import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

/**
 * The two steps of an Emergency Exodus, the new server played by the test.
 *
 * <p>T8 {@code identity.EmergencyFlowTest} before phase 2 of HiF T8-VERS-T7.md.
 */
public class EmergencyExodusRunTest {

    private static final String OLD = "https://a.hif.test";
    private static final String NEW = "https://c.hif.test";

    private final List<String> calls = new ArrayList<>();
    private final meshDocument.key device = meshDocument.key.of(new byte[32]);
    private @Nullable Ark kept;
    private @Nullable String former;
    private @Nullable String failAt;
    private @Nullable String failReason;
    private EmergencyExodusFlow flow;

    private final List<String> steps = new ArrayList<>();
    private @Nullable String failedStep;
    private @Nullable String failedReason;
    private @Nullable String doneServer;

    @Before
    public void build() {
        kept = Ark.of(new identityHeld("hif1abc", 1, "ca.r.d", "co.p.y", List.of("bi.r.th", "mo.v.e"),
                List.of("ro.ta.tion")), OLD);
        former = null;
        failAt = null;
        flow = EmergencyExodusFlow.create(new EmergencyExodusFlow.Keeper() {
            @Override
            public @Nullable Ark kept() {
                return kept;
            }

            @Override
            public meshDocument.key device() {
                return device;
            }

            @Override
            public void former(String server) {
                former = server;
            }
        }, url -> {
            assertEquals(NEW, url);
            return new EmergencyExodusFlow.NewServer() {
                @Override
                public result<emergencyOffer> offer(List<String> file, boolean acceptExclusion) {
                    assertEquals(List.of("bi.r.th", "mo.v.e", "ro.ta.tion", "ca.r.d"), file);
                    return answer("offer", new emergencyOffer("hif1abc", 1, "digest", NEW, "keyC"));
                }

                @Override
                public result<List<String>> emergency(List<String> file, emergencyOffer offer, meshDocument.key key,
                                                      @Nullable String copy, String email, String password,
                                                      @Nullable String name) {
                    assertEquals("keyC", offer.key());
                    assertSame(device, key);
                    assertEquals("co.p.y", copy);
                    assertEquals("ana@hif.test", email);
                    assertEquals("Nouveau-Mot-De-Passe-1!", password);
                    assertNull(name);
                    return answer("emergency", List.of("em.er.gency"));
                }
            };
        });
    }

    private <T> result<T> answer(String call, T value) {
        calls.add(call);
        return call.equals(failAt) ? result.failure(failReason) : result.success(value);
    }

    private void run() {
        flow.run(NEW, "ana@hif.test", "Nouveau-Mot-De-Passe-1!", null, new EmergencyExodusFlow.Progress() {
            @Override
            public void step(EmergencyExodusFlow.Step step) {
                steps.add(step.name());
            }

            @Override
            public void failed(EmergencyExodusFlow.Step step, @Nullable String reason) {
                failedStep = step.name();
                failedReason = reason;
            }

            @Override
            public void done(String server) {
                doneServer = server;
            }
        });
    }

    @Test
    public void theNewServerBecomesTheMasterAndTheOldOneIsRemembered() {
        assertTrue(flow.possible());
        run();
        assertEquals(List.of("offer", "emergency"), calls);
        assertEquals(List.of("OFFER", "EMERGENCY"), steps);
        assertEquals(NEW, doneServer);
        assertNull(failedStep);
        // the Ruin's choices are offered when it answers again
        assertEquals(OLD, former);
    }

    @Test
    public void withoutAnArkNothingIsAsked() {
        kept = null;
        assertFalse(flow.possible());
        run();
        assertTrue(calls.isEmpty());
        assertEquals("OFFER", failedStep);
        assertEquals(EmergencyExodusFlow.NO_KEPT, failedReason);
        assertNull(former);
    }

    @Test
    public void anArkWithoutChainCannotCarryAnEmergency() {
        kept = new Ark("hif1abc", 1, "ca.r.d", "co.p.y", List.of(), List.of(), OLD);
        assertFalse(flow.possible());
        run();
        assertTrue(calls.isEmpty());
        assertEquals(EmergencyExodusFlow.NO_KEPT, failedReason);
    }

    @Test
    public void aRefusedConsentKeepsTheOldMasterUnremembered() {
        failAt = "emergency";
        failReason = "noDevice";
        run();
        assertEquals(List.of("offer", "emergency"), calls);
        assertEquals("EMERGENCY", failedStep);
        assertEquals("noDevice", failedReason);
        assertNull(doneServer);
        assertNull(former);
    }

    @Test
    public void aRefusedOfferStopsBeforeTheConsent() {
        failAt = "offer";
        failReason = "server_full";
        run();
        assertEquals(List.of("offer"), calls);
        assertEquals("OFFER", failedStep);
        assertEquals("server_full", failedReason);
        assertNull(former);
    }

    @Test
    public void aServerThatTookOverAlreadyEndsTheEmergencyAndKeepsTheRuin() {
        // an earlier attempt went through, its answer lost on the way (review of 2026-12-08)
        failAt = "offer";
        failReason = "selfMaster";
        run();
        assertEquals(List.of("offer"), calls);
        assertNull(failedStep);
        assertEquals(NEW, doneServer);
        assertEquals("its choices are offered when it answers again", OLD, former);
    }

    @Test
    public void theOldMasterItselfIsNoEmergencyTarget() {
        kept = Ark.of(new identityHeld("hif1abc", 1, "ca.r.d", "co.p.y", List.of("bi.r.th", "mo.v.e"),
                List.of("ro.ta.tion")), NEW + "/");
        failAt = "offer";
        failReason = "selfMaster";
        run();
        assertEquals("OFFER", failedStep);
        assertEquals("selfMaster", failedReason);
        assertNull(doneServer);
        assertNull(former);
    }
}
