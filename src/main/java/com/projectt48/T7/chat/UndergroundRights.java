package com.projectt48.T7.chat;

/**
 * What an account may do on a Temple, by the rules of HiF (UNDERGROUND.md §6.3): in the Underground it has the rights of
 * the Masters, but nobody votes nor reports there, it buys nothing, creates no protected group, and its points are frozen.
 * HiF refuses the same; the host hides or explains what would be refused.
 *
 * @param votes           it may vote for a message
 * @param reports         it may report an account or a content
 * @param purchases       it may buy an item of a circle
 * @param protectedGroups it may create a protected group
 * @param points          its points move
 */
public record UndergroundRights(boolean votes, boolean reports, boolean purchases, boolean protectedGroups, boolean points) {

    /** The rights of an account of the Underground ({@code inside}) or of everyone else. */
    public static UndergroundRights of(boolean inside) {
        return new UndergroundRights(!inside, !inside, !inside, !inside, !inside);
    }
}
