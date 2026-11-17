package com.projectt48.T7.records;

/**
 * The identity a HiF gives itself on its card (HiF beta-61, owner, 2026-11-17): the name, the description and the
 * version of the logo its administration set. The logo is read apart, at
 * {@link com.projectt48.T7.api.resources#instanceLogoUrl}; its version changes with its bytes.
 *
 * @param name        the name of the instance; empty when not set (show the address instead)
 * @param description what the instance is about; empty when not set
 * @param logo        the version of its logo; empty without a logo
 */
public record instanceProfile(String name, String description, String logo) {

    /** A server that says nothing of itself (not set, or older than HiF beta-61). */
    public static final instanceProfile NONE = new instanceProfile("", "", "");

    public instanceProfile {
        name = name == null ? "" : name.strip();
        description = description == null ? "" : description.strip();
        logo = logo == null ? "" : logo.strip();
    }

    public boolean hasLogo() {
        return !logo.isEmpty();
    }

    public boolean isEmpty() {
        return name.isEmpty() && description.isEmpty() && logo.isEmpty();
    }
}
