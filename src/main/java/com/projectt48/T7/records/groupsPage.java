package com.projectt48.T7.records;

import com.projectt48.T6.model.modelGroup;

import java.util.List;

/**
 * One page of the groups of a type (HiF {@code selectGroupPage}, 2.0.0-beta-88).
 *
 * @param groups the groups of the page, the most followed first; some may be left out (the thirteenth circle), so a
 *               page may hold fewer groups than asked for
 * @param next   where the next page starts: the {@code from} to ask for it
 * @param more   whether there may be a next page
 */
public record groupsPage(List<modelGroup> groups, int next, boolean more) {
}
