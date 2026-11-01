/*
 *
 */
package com.projectt48.T7.records;

/**
 * Where to read a file of the resource server, and whether the session token goes with the request.
 *
 * @param url        the complete address, on the HiF base only
 * @param needsToken true for a user file ({@code RessourceUser/...}), which HiF serves only to a
 *                   session; false for a default image ({@code RessourceDefaultT8/...}), which is public.
 *                   The token must not be sent when this is false.
 */
public record resourceLocation(String url, boolean needsToken) {
}
