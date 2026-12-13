package com.projectt48.T7.records;

/**
 * The personal space of an account (HiF SUIVIS-ESPACES.md, owner 2026-12-12): a private group, one per account,
 * created by HiF at the first call that asks for it.
 *
 * @param idGroup    the space
 * @param idOwner    its owner
 * @param membership where the caller stands in it, as HiF stores it: {@code suivi} (member), {@code request} (asked to
 *                   enter), {@code banned}, a left state, or empty (no link)
 * @param created    this call created it
 */
public record spaceInfo(String idGroup, String idOwner, String membership, boolean created) {

    /** The caller reads and writes in the space. */
    public boolean isMember() {
        return "suivi".equals(membership);
    }

    /** The caller asked to enter and waits for the owner. */
    public boolean isAsking() {
        return "request".equals(membership);
    }
}
