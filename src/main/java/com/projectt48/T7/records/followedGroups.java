/*
 *
 */
package com.projectt48.T7.records;

import com.projectt48.T6.model.modelGroup;
import com.projectt48.T6.model.modelRequestGroup;

import java.util.List;

/**
 * Ce que rapporte {@code selectGroupSuivi} : les groupes suivis, et l'état de la demande qui lie
 * l'utilisateur à chacun d'eux.
 *
 * <p>Les deux voyagent ensemble parce qu'ils sont produits par la même requête. Ils restent
 * distincts parce qu'un groupe ne change pas selon qui le regarde, alors que la demande, si.
 */
public record followedGroups(List<modelGroup> groups, List<modelRequestGroup> requests) {
}
