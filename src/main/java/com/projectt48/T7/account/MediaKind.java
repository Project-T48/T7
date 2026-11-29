package com.projectt48.T7.account;

/**
 * A kind of media a message may carry, and the name of the circle's right that allows it, as HiF names it (HiF
 * T8-VERS-T7.md, phase 5).
 */
public enum MediaKind {
    IMAGE("imageMedia"),
    VIDEO("videoMedia"),
    SOUND("sonMedia");

    private final String right;

    MediaKind(String right) {
        this.right = right;
    }

    /** The name of the right in the circle rights HiF computes. */
    public String right() {
        return right;
    }
}
