package com.projectt48.T7.startup;

import com.projectt48.T6.model.modelGroup;
import com.projectt48.T6.model.modelRequestGroup;

import java.util.List;

/**
 * The groups the startup read, sorted as the tabs show them: the Temple gives one list, the sorting by type is a need
 * of the display (HiF T8-VERS-T7.md, phase 7).
 *
 * @param all        the most followed open groups, then the groups the account follows
 * @param publics    the most followed public groups (no type said: public)
 * @param protecteds the most followed protected groups
 * @param privates   the most followed private groups
 * @param requests   the ties {@code followedBy} gave: the account's own and the requests to its groups
 */
public record StartupGroups(List<modelGroup> all, List<modelGroup> publics, List<modelGroup> protecteds,
                            List<modelGroup> privates, List<modelRequestGroup> requests) {
}
