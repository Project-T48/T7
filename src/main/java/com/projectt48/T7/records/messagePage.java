package com.projectt48.T7.records;

import com.projectt48.T6.model.modelMessageGroup;

import java.util.List;

/**
 * One page of a group's messages (HiF {@code selectMessageOneGroup} with {@code limit}, 2.0.0-beta-97; owner,
 * 2026-12-06: « une vraie pagination »).
 *
 * @param messages the messages of the page, in the order they were written; some may be left out (the thirteenth
 *                 circle) without making the page shorter
 * @param more     whether older messages are left: the next page is asked before the first message of this one. A HiF
 *                 older than 2.0.0-beta-97 gives the whole history and never says it: {@code false}
 */
public record messagePage(List<modelMessageGroup> messages, boolean more) {
}
