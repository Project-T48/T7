package com.projectt48.T7.internal.vigil;

import com.projectt48.T7.vigil.VigilPlace;
import com.projectt48.T7.vigil.VigilProblem;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * One ephemeral Vigil for the whole account, whatever server launches it (owner, 2026-11-22), and the codes of the
 * reasons (T8's MeshPlaceTest and MeshTexts before phase 9 of HiF T8-VERS-T7.md).
 */
public class VigilRulesTest {

    private static final String B = "https://b.exemple.org";

    @Test
    public void theServerWhereItLivesOpensIt() {
        assertEquals(VigilPlace.HERE, VigilRules.place("", true, ""));
        assertEquals(VigilPlace.HERE, VigilRules.place(B, false, "https://B.exemple.org:443/"));
    }

    @Test
    public void heldElsewhereItStaysWhereItIs() {
        assertEquals(VigilPlace.ELSEWHERE, VigilRules.place("", true, B));
        assertEquals(VigilPlace.ELSEWHERE, VigilRules.place(B, true, ""));
    }

    @Test
    public void notHeldItMoves() {
        assertEquals(VigilPlace.MOVED, VigilRules.place("", false, B));
        assertEquals(VigilPlace.MOVED, VigilRules.place(B, false, ""));
    }

    @Test
    public void emptyAndNullAreTheMainServer() {
        assertTrue(VigilRules.sameServer(null, ""));
        assertFalse(VigilRules.sameServer(null, B));
        assertTrue(VigilRules.sameServer(B + "/", "HTTPS://b.exemple.org:443"));
    }

    @Test
    public void eachReasonHasItsCodeAsT8ShowedIt() {
        assertEquals(VigilProblem.COMPLEX, VigilProblem.of("complex"));
        assertEquals(VigilProblem.CIRCLE13, VigilProblem.of("circle13"));
        assertEquals("closed and deleted say the same", VigilProblem.CLOSED, VigilProblem.of("deleted"));
        assertEquals(VigilProblem.CLOSED, VigilProblem.of("closed"));
        assertEquals("stream and network say the same", VigilProblem.NETWORK, VigilProblem.of("stream"));
        assertEquals(VigilProblem.NETWORK, VigilProblem.of("network"));
        assertEquals("no engine on this device", VigilProblem.WEBRTC, VigilProblem.of("webrtc"));
        assertEquals(VigilProblem.OTHER, VigilProblem.of("something new"));
        assertEquals(VigilProblem.OTHER, VigilProblem.of(null));
        assertEquals("the case counts, as in T8's switch", VigilProblem.OTHER, VigilProblem.of("Complex"));
    }
}
