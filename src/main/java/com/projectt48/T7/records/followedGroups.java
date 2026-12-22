/*
 *
 */
package com.projectt48.T7.records;

import com.projectt48.T6.model.modelGroup;
import com.projectt48.T6.model.modelRequestGroup;

import java.util.List;

/**
 * What {@code selectGroupSuivi} brings back: the followed groups, and the state of the request that ties the user to
 * each of them.
 *
 * <p>Both travel together because they are produced by the same query. They stay distinct because a group does not
 * change depending on who looks at it, whereas the request does.
 */
public record followedGroups(List<modelGroup> groups, List<modelRequestGroup> requests) {
}
