/*
 *
 */
package com.projectt48.T7.records;

import com.projectt48.T6.model.modelAlert;

import java.util.List;

/**
 * The alerts a session missed (route {@code selectAlerts}, HiF 2.0.0-beta-54): kept by HiF for the sessions that were
 * not open, signed for the account with the key of their kind as it is today.
 *
 * @param alerts   oldest first; each is read like an alert of the stream ({@code alerts.verified} and its body)
 * @param keepDays the days HiF keeps them, set by its administration: the host keeps its own list as long
 */
public record missedAlerts(List<modelAlert> alerts, int keepDays) {
}
