/*
 *
 */
package com.projectt48.T7.records;

/**
 * What the server that receives an emergency migration answers before the consent (route {@code identityEmergency},
 * step {@code identity}, IDENTITY.md §5.7 of HiF): what the device of the host signs.
 *
 * @param id      the global id
 * @param version the version of the last link (the emergency link will be {@code version + 1})
 * @param basis   the digest of the card the emergency rests on
 * @param origin  the address of the server that becomes the master
 * @param key     its public key, base64url
 */
public record emergencyOffer(String id, long version, String basis, String origin, String key) {
}
