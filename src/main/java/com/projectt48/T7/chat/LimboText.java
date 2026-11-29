package com.projectt48.T7.chat;

/**
 * A text written in a group that HiF has not recorded yet: kept on the device until it is, with its own id and date,
 * so that sending it again records the same message (HiF {@code MessageRecord}).
 *
 * @param relayed already relayed on the stream to the members connected: not relayed again once recorded
 */
public record LimboText(String idGroup, String idUser, String idMessage, String text, long date, boolean relayed) {
}
