package com.projectt48.T7.temple;

import com.projectt48.T6.model.modelGroup;
import com.projectt48.T6.model.modelRequestGroup;

import java.util.List;

/**
 * What one Shrine gives the group tabs (HiF T8-VERS-T7.md, phase 4), sorted as the Sanctuary's.
 *
 * @param server     the Shrine's id ({@code TempleKey.server})
 * @param followed   the groups the account follows there (« Suivi »)
 * @param publics    the most followed public groups not followed (no type said: public)
 * @param protecteds the most followed protected groups not followed
 * @param privates   the most followed private groups not followed
 * @param requests   the requests waiting for an answer there, as the Sanctuary's « Demandes »
 * @param tied       every group the account is tied to there (the groups those requests name)
 */
public record ShrineLists(String server, List<modelGroup> followed, List<modelGroup> publics,
                          List<modelGroup> protecteds, List<modelGroup> privates, List<modelRequestGroup> requests,
                          List<modelGroup> tied) {
}
