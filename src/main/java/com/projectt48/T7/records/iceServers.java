package com.projectt48.T7.records;

import java.util.List;

/**
 * How to reach STUN and the relay of HiF (route {@code mesh}, action {@code ice}): what the host hands to WebRTC.
 *
 * @param urls       {@code stun:host:port} and {@code turn:host:port?transport=udp}
 * @param username   short-lived TURN name
 * @param credential its password
 * @param expiresAt  when they stop working (milliseconds); T7 asks again before
 */
public record iceServers(List<String> urls, String username, String credential, long expiresAt) {
}
