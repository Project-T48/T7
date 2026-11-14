package com.projectt48.T7.api;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** The refusals of a full HiF (HiF 2.0.0-beta-34). */
public class capacityTest {

    @Test
    public void onlyA1013ForTheCapacityIsARefusalForNow() {
        assertTrue(capacity.refusedStream(1013, "server_full"));
        assertTrue(capacity.refusedStream(1013, "server_busy"));
        assertFalse("the maintenance is told elsewhere", capacity.refusedStream(1013, "maintenance"));
        assertFalse(capacity.refusedStream(1000, "server_full"));
        assertFalse(capacity.refusedStream(1013, null));
    }

    @Test
    public void aFullHiFIsReadFromTheFailure() {
        assertTrue(capacity.full("server_full"));
        assertFalse(capacity.full("registrationClosed"));
        assertFalse(capacity.full(null));
    }
}
