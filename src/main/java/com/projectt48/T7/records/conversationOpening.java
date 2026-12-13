package com.projectt48.T7.records;

/**
 * What HiF answers when a conversation between two accounts is opened or a request answered (HiF CONVERSATIONS.md,
 * owner 2026-12-08).
 *
 * @param outcome what happened: {@code created} or {@code asked} (the other account is asked), {@code accepted},
 *                {@code open} (both accounts are in it), {@code alreadyAsked}, {@code waitRetry} (refused less than 7
 *                days ago: wait until {@code retryAt}), {@code refused}, {@code withdrawn}, {@code self},
 *                {@code circle13}, {@code none} (unknown account, or no request waiting), {@code busy} (too many
 *                requests in a short time, HiF DEFENSE.md: nothing was asked, wait until {@code retryAt})
 * @param idGroup the conversation, a private group locked to the two accounts
 * @param retryAt after a refusal, from when the same account may ask again (milliseconds since the epoch); 0 otherwise
 */
public record conversationOpening(String outcome, String idGroup, long retryAt) {

    /** Both accounts are in the conversation: it can be opened and written in. */
    public boolean isOpen() {
        return "open".equals(outcome) || "accepted".equals(outcome);
    }

    /** Too many requests in a short time (HiF Aegis): nothing was asked, try again from {@code retryAt}. */
    public boolean isBusy() {
        return "busy".equals(outcome);
    }

    /** The other account is asked, or already was: the conversation waits for its answer. */
    public boolean isWaiting() {
        return "created".equals(outcome) || "asked".equals(outcome) || "alreadyAsked".equals(outcome);
    }
}
