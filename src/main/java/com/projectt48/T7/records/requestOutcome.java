package com.projectt48.T7.records;

/**
 * What HiF answers to a request between two accounts: following one, or an invitation into a group (HiF
 * SUIVIS-ESPACES.md, owner 2026-12-12).
 *
 * @param outcome what happened. Following: {@code asked}, {@code alreadyAsked}, {@code accepted}, {@code following},
 *                {@code waitRetry}, {@code refused}, {@code withdrawn}, {@code ended}, {@code none}, {@code self},
 *                {@code circle13}. Invitation: {@code invited}, {@code alreadyInvited}, {@code accepted},
 *                {@code member}, {@code banned}, {@code waitRetry}, {@code refused}, {@code withdrawn},
 *                {@code notCreator}, {@code full}, {@code level}, {@code none}, {@code self}, {@code circle13}, {@code groupFrozen}. Both:
 *                {@code busy} (too many requests in a short time, HiF DEFENSE.md: wait until {@code retryAt})
 * @param retryAt after a refusal or a {@code busy}, from when the same account may ask again (milliseconds since the
 *                epoch); 0 otherwise
 */
public record requestOutcome(String outcome, long retryAt) {

    /** The other account is asked or invited, or already was: it waits for its answer. */
    public boolean isWaiting() {
        return "asked".equals(outcome) || "alreadyAsked".equals(outcome) || "invited".equals(outcome)
                || "alreadyInvited".equals(outcome);
    }

    /** Too many requests in a short time (HiF Aegis): nothing was asked, try again from {@code retryAt}. */
    public boolean isBusy() {
        return "busy".equals(outcome);
    }

    /** The follow or the membership is in place: accepted now, or already. */
    public boolean isDone() {
        return "accepted".equals(outcome) || "following".equals(outcome) || "member".equals(outcome);
    }
}
