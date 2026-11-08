/*
 *
 */
package com.projectt48.T7.records;

import java.util.List;

/**
 * Ce que le maître remet de l'identité du compte connecté (route {@code identityDocuments}, IDENTITY.md §5.1, §5.3) :
 * des documents signés, que l'hôte garde tels quels. La copie se range chiffrée (Keystore), exclue des sauvegardes.
 *
 * @param id      l'identifiant global
 * @param version la version du compte
 * @param card    la fiche publique ({@code hif.card}, JWS compact)
 * @param copy    la copie complète du compte ({@code hif.copy}, JWS compact)
 * @param chain   la chaîne des maîtres, de la naissance au dernier maillon
 * @param keys    les rotations et révocations de la clé du maître
 */
public record identityHeld(String id, long version, String card, String copy, List<String> chain, List<String> keys) {
}
