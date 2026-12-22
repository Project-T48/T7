/*
 *
 */
package com.projectt48.T7.api;

import com.projectt48.T6.enums.enumRefReturnDelete;
import com.projectt48.T6.model.modelMessageGroup;
import com.projectt48.T7.internal.net.reader;
import com.projectt48.T7.internal.net.transport;
import com.projectt48.T7.records.messagePage;
import com.projectt48.T7.records.serverResponse;
import com.projectt48.T7.records.result;
import org.jspecify.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The messages: send them, edit them, read them back, rate them.
 *
 * <h2>Writing is not broadcasting</h2>
 * These calls <strong>record</strong> a message; they do not broadcast it. Broadcasting to the other members goes
 * through the real-time stream — {@code stream().send(...)} with the matching functional key. A message recorded
 * without being announced will only appear to the others the next time they read the group again.
 */
public final class messages {

    private final transport transport;

    messages(transport transport) {
        this.transport = transport;
    }

    /**
     * The reason {@link #send} fails with when the group forbids text (HiF APRES-TESTS.md §3): only a media alone,
     * without a caption, may be posted there.
     */
    public static final String REASON_FORBIDDEN_TEXT = "forbidden_text";

    /** The reason {@link #send} fails with when the text holds a link and the group forbids links. */
    public static final String REASON_FORBIDDEN_LINK = "forbidden_link";

    /**
     * The reason {@link #before} fails with when HiF knows neither the message it was asked to start before nor its
     * date (HiF {@code GroupMessageRows.REASON_UNKNOWN_CURSOR}).
     */
    public static final String REASON_UNKNOWN_CURSOR = "before";

    /** The most messages one page holds on HiF; a larger page is asked as this one ({@code GroupMessageRows.MAX_PAGE}). */
    public static final int MAX_PAGE = 500;

    /**
     * Records a message in a group.
     *
     * @param idMessage    identifier chosen by the client
     * @param mediaContent true if the message carries media, recorded separately by {@link #attachMedia}
     */
    public result<String> send(String idGroup, String idUser, String idMessage,
                                    String message, boolean mediaContent, long date) {
        final Map<String, String> parameters = new LinkedHashMap<>();
        parameters.put("idGroup", idGroup);
        parameters.put("idUser", idUser);
        parameters.put("idMessage", idMessage);
        parameters.put("message", message);
        // the server reads an integer, not a boolean: "true" would throw a NumberFormatException there
        parameters.put("mediaContent", mediaContent ? "1" : "0");
        parameters.put("date", String.valueOf(date));

        return returnCode(transport.call("insertMessage", parameters));
    }

    /**
     * Records a message in a form (HiF FORMATS.md): the number of its media lets HiF check what the form carries.
     * Checked here first ({@link com.projectt48.T7.chat.MessageFormats#problem}); HiF refuses with
     * {@link #REASON_FORMAT} what does not hold.
     *
     * @param media  the kinds of its media, in the order {@link #attachMedia} sends them
     * @param format its form; {@code null} for a classic message
     */
    public result<String> send(String idGroup, String idUser, String idMessage, String message,
                               java.util.List<com.projectt48.T6.enums.enumRefMedia> media,
                               com.projectt48.T6.model.format.@Nullable modelMessageFormat format, long date) {
        if (format != null) {
            final String problem = com.projectt48.T7.chat.MessageFormats.problem(format, media);
            if (problem != null) return result.failure(REASON_FORMAT);
        }
        final Map<String, String> parameters = new LinkedHashMap<>();
        parameters.put("idGroup", idGroup);
        parameters.put("idUser", idUser);
        parameters.put("idMessage", idMessage);
        parameters.put("message", message);
        // HiF 127 and later read the count; older ones only whether it is 0
        parameters.put("mediaContent", String.valueOf(media.size()));
        parameters.put("date", String.valueOf(date));
        if (format != null) parameters.put("format", FORMAT_JSON.toJson(format));
        return returnCode(transport.call("insertMessage", parameters));
    }

    /** The reason a message in a form fails with when the form does not hold (HiF {@code MessageFormats}). */
    public static final String REASON_FORMAT = "format";

    private static final com.google.gson.Gson FORMAT_JSON = new com.google.gson.Gson();

    /**
     * Edits a message already sent. The server keeps the history: an edit is added, it does not replace.
     */
    public result<String> update(String idGroup, String idMessage, String newMessage, long date) {
        final Map<String, String> parameters = new LinkedHashMap<>();
        parameters.put("idGroup", idGroup);
        parameters.put("idMessage", idMessage);
        parameters.put("newMessage", newMessage);
        parameters.put("date", String.valueOf(date));

        return returnCode(transport.call("updateMessage", parameters));
    }

    /**
     * Deletes a message of the caller, and the files its media stored on the server.
     *
     * <p>HiF takes the author from the session: only the author can delete a message, and the
     * caller never names a user. The message record, its edit history and its media rows are removed,
     * then the folder {@code RessourceUser/<author>/ressources_Group_<idGroup>/media_message_<idMessage>/}
     * is purged. Votes already given are kept: points once earned are not taken back.
     *
     * <p>Like everything that writes, this does not tell the other members. They keep the message on
     * screen until they reload the group, and a read of one of its media then answers 404
     * (see {@code resources.classify}). A client that wants the others to drop it at once has to say so
     * on the real-time stream; HiF has no such announcement for a deletion.
     *
     * @return {@link enumRefReturnDelete#ok} when it was deleted, {@link enumRefReturnDelete#notFound}
     *         when there was nothing to delete for this caller (no such message, or not theirs: the
     *         server does not say which); a failure for a missing session, a refused or unreachable
     *         call (reason {@code http-429}: too many deletions, retry later)
     */
    public result<enumRefReturnDelete> delete(String idGroup, String idMessage) {
        final Map<String, String> parameters = new LinkedHashMap<>();
        parameters.put("idGroup", idGroup);
        parameters.put("idMessage", idMessage);

        return deleteCode(transport.call("deleteMessage", parameters));
    }

    /**
     * Votes for a message. A vote is final and only counts once: the server answers {@code ok} if it records it,
     * {@code exist} if this account had already voted, {@code author} for its own message. Only {@code ok} is
     * announced to the other members. A vote costs the voter 1 point divided by the weight of their circle (HiF
     * 2.0.0-beta-19): without enough spendable points it is a failure {@code points}.
     *
     * @param idUserRequest the author of the point, distinct from the message's author
     */
    public result<String> togglePoint(String idGroup, String idMessage, String idUserAuthor, String idUserRequest) {
        final Map<String, String> parameters = new LinkedHashMap<>();
        parameters.put("idGroup", idGroup);
        parameters.put("idMessage", idMessage);
        parameters.put("idUser", idUserAuthor);
        parameters.put("idUserRequest", idUserRequest);

        return returnCode(transport.call("insertActionMessage", parameters));
    }

    /**
     * Attaches a media to a message. The media itself is uploaded elsewhere: this call only records its description
     * and its address.
     */
    public result<String> attachMedia(String idMessage, String idMedia, String idUser, String name,
                                         String description, String extension, String url, long size, long date) {
        final Map<String, String> parameters = new LinkedHashMap<>();
        parameters.put("idMessage", idMessage);
        parameters.put("idMedia", idMedia);
        parameters.put("idUser", idUser);
        parameters.put("name", name);
        parameters.put("descriptif", description);
        parameters.put("extension", extension);
        parameters.put("url", url);
        parameters.put("size", String.valueOf(size));
        parameters.put("date", String.valueOf(date));

        return returnCode(transport.call("insertMediaGroup", parameters));
    }

    /**
     * A group's messages.
     */
    public result<List<modelMessageGroup>> ofGroup(String idGroup) {
        final serverResponse response = transport.call("selectMessageOneGroup", Map.of("idGroup", idGroup));
        if (!response.successful()) return result.failure(response.reason());

        // the answer does not repeat the group's identifier in each message: it is known from the call, it is put
        // back here so that the model is complete
        final List<modelMessageGroup> messages = reader.list(response.data(), "MessageGroup", modelMessageGroup.class);
        for (modelMessageGroup message : messages) message.setIdGroup(idGroup);
        return result.success(messages);
    }

    /**
     * The latest messages of a group, {@code limit} at most (owner, 2026-12-06: « une vraie pagination »; HiF
     * 2.0.0-beta-97). The older ones come page by page with {@link #before}. A HiF older than beta-97 gives the whole
     * history, and a page that never says {@code more}.
     *
     * @param limit the size of the page, 1 to {@link #MAX_PAGE}: a size out of these bounds is brought back into them
     */
    public result<messagePage> latest(String idGroup, int limit) {
        final Map<String, String> parameters = new LinkedHashMap<>();
        parameters.put("idGroup", idGroup);
        parameters.put("limit", String.valueOf(pageSize(limit)));
        return page(idGroup, transport.call("selectMessageOneGroup", parameters));
    }

    /**
     * The {@code limit} messages of a group written before {@code oldest}, the oldest message the caller holds: the
     * page above the ones it shows. Its date goes along, so that HiF still places the page when the message was deleted
     * meanwhile; a message HiF does not know, without a date, fails with {@link #REASON_UNKNOWN_CURSOR}.
     *
     * @param limit the size of the page, 1 to {@link #MAX_PAGE}: a size out of these bounds is brought back into them
     */
    public result<messagePage> before(String idGroup, modelMessageGroup oldest, int limit) {
        final Map<String, String> parameters = new LinkedHashMap<>();
        parameters.put("idGroup", idGroup);
        parameters.put("limit", String.valueOf(pageSize(limit)));
        if (oldest.getIdMessage() != null && !oldest.getIdMessage().isEmpty()) {
            parameters.put("before", oldest.getIdMessage());
        }
        if (oldest.getDate() > 0) parameters.put("beforeDate", String.valueOf(oldest.getDate()));
        if (!parameters.containsKey("before") && !parameters.containsKey("beforeDate")) {
            // nothing to place the page with: HiF would give the latest messages, not older ones
            return result.failure(REASON_UNKNOWN_CURSOR);
        }
        return page(idGroup, transport.call("selectMessageOneGroup", parameters));
    }

    /**
     * The latest messages of each group in one call, {@code limit} at most per group: what opening a session reads. An
     * older page is asked group by group ({@link #before}).
     *
     * @return one page per group HiF answered for, in the order of its answer
     */
    public result<Map<String, messagePage>> latestOfGroups(List<String> idGroups, int limit) {
        final Map<String, String> parameters = new LinkedHashMap<>();
        parameters.put("idGroups", String.join(",", idGroups));
        parameters.put("limit", String.valueOf(pageSize(limit)));
        final serverResponse response = transport.call("selectMessageMultipleGroup", parameters);
        if (!response.successful()) return result.failure(response.reason());

        final List<String> withMore = reader.texts(response.data(), "HasMore");
        final Map<String, messagePage> pages = new LinkedHashMap<>();
        for (Map.Entry<String, List<modelMessageGroup>> entry
                : reader.grouped(response.data(), "MessageGroup", "GroupId", modelMessageGroup.class).entrySet()) {
            for (modelMessageGroup message : entry.getValue()) message.setIdGroup(entry.getKey());
            pages.put(entry.getKey(), new messagePage(entry.getValue(), withMore.contains(entry.getKey())));
        }
        return result.success(pages);
    }

    /** A page size HiF takes: 1 to {@link #MAX_PAGE}. */
    static int pageSize(int limit) {
        return Math.max(1, Math.min(MAX_PAGE, limit));
    }

    private static result<messagePage> page(String idGroup, serverResponse response) {
        if (!response.successful()) return result.failure(response.reason());
        final List<modelMessageGroup> messages = reader.list(response.data(), "MessageGroup", modelMessageGroup.class);
        for (modelMessageGroup message : messages) message.setIdGroup(idGroup);
        return result.success(new messagePage(messages, reader.flag(response.data(), "HasMore")));
    }

    /**
     * The messages of several groups in one call — what the opening of a session uses, so as not to chain one call
     * per followed group.
     *
     * <p>The server files the messages by group, under keys {@code GroupId<identifier>}; the identifier is put back
     * in each message so that the returned list can be used flat.
     *
     * @param idGroups the identifiers of the wanted groups
     */
    public result<List<modelMessageGroup>> ofGroups(List<String> idGroups) {
        final serverResponse response = transport.call("selectMessageMultipleGroup",
                Map.of("idGroups", String.join(",", idGroups)));
        if (!response.successful()) return result.failure(response.reason());

        final List<modelMessageGroup> messages = new ArrayList<>();
        for (Map.Entry<String, List<modelMessageGroup>> entry
                : reader.grouped(response.data(), "MessageGroup", "GroupId", modelMessageGroup.class).entrySet()) {
            for (modelMessageGroup message : entry.getValue()) {
                message.setIdGroup(entry.getKey());
                messages.add(message);
            }
        }
        return result.success(messages);
    }

    /**
     * The answer of a deletion: the state says whether the call went through, {@code Code_Return}
     * what the server did. A code that is not one of {@link enumRefReturnDelete} is a newer server's
     * word, not a success to guess at.
     */
    static result<enumRefReturnDelete> deleteCode(serverResponse response) {
        if (!response.successful()) return result.failure(response.reason());
        final @Nullable String code = reader.text(response.data(), "Code_Return", "reussite");
        if (code == null) return result.failure(serverResponse.REASON_UNREADABLE);
        try {
            return result.success(enumRefReturnDelete.valueOf(code));
        } catch (IllegalArgumentException unknown) {
            return result.failure(serverResponse.REASON_UNREADABLE);
        }
    }

    /**
     * The message-writing servlets return no code: their verdict lies in the answer's status, which {@code transport}
     * has already read. {@code ok} therefore stands for success.
     */
    private result<String> returnCode(serverResponse response) {
        if (!response.successful()) return result.failure(response.reason());
        final @Nullable String code = reader.text(response.data(), "Code_Return", "reussite");
        return result.success(code != null ? code : "ok");
    }
}
