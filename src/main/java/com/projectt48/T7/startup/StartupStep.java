package com.projectt48.T7.startup;

/**
 * A step of the startup sequence that may fail, by its key (HiF T8-VERS-T7.md, phase 7). The host names each one in
 * its error window (defect D6: the window showed the key as it is).
 */
public enum StartupStep {
    VERSIONS("versions"),
    CIRCLES("circles"),
    NEWS("news"),
    REPORTED("reported"),
    POINTS("points"),
    GROUPS("groups"),
    FOLLOWED("followed"),
    /** The sequence itself failed (an unexpected answer, an unreadable value). */
    SEQUENCE("sequence");

    private final String key;

    StartupStep(String key) {
        this.key = key;
    }

    /** The key of the step, as the host's error window received it before phase 7. */
    public String key() {
        return key;
    }
}
