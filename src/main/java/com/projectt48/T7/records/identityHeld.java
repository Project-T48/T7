/*
 *
 */
package com.projectt48.T7.records;

import java.util.List;

/**
 * What the master hands over of the signed-in account's identity (route {@code identityDocuments}, IDENTITY.md §5.1,
 * §5.3): signed documents, which the host keeps as they are. The copy is stored encrypted (Keystore), excluded from
 * backups.
 *
 * @param id      the global identifier
 * @param version the account's version
 * @param card    the public card ({@code hif.card}, compact JWS)
 * @param copy    the complete copy of the account ({@code hif.copy}, compact JWS)
 * @param chain   the chain of masters, from birth to the last link
 * @param keys    the rotations and revocations of the master's key
 */
public record identityHeld(String id, long version, String card, String copy, List<String> chain, List<String> keys) {
}
