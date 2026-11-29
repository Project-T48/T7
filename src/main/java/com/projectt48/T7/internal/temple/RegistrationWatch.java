package com.projectt48.T7.internal.temple;

/**
 * Whether HiF answered the registrations of groups sent on the stream.
 *
 * <p>Defect D10 (tests of 2026-11-24): a registration armed the auto-closing of the stream, which only HiF's answer
 * lifted; a registration left without answer closed a stream that worked, 30 s later (Ben's stream, after Cleo accepted
 * him in her group). A registration without answer is now sent again once, and the stream stays open.
 *
 * <p>HiF answers a registration with the groups granted, without saying which registration it answers: an answer
 * counts for every registration sent before it.
 *
 * <p>T8 {@code webSocket.RegistrationWatch} before phase 3 of HiF T8-VERS-T7.md.
 */
final class RegistrationWatch {

    private long sent = 0;
    private long answered = 0;

    /** A registration leaves: its number, to ask later whether it was answered. */
    synchronized long sent() {
        return ++sent;
    }

    /** HiF answered: every registration sent so far is answered. */
    synchronized void answered() {
        answered = sent;
    }

    /** True when no answer came since this registration was sent. */
    synchronized boolean unanswered(long number) {
        return answered < number;
    }
}
