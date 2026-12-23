/*
 *
 */
package com.projectt48.T7.api;

import com.projectt48.T6.model.modelGroupExclusion;
import com.projectt48.T6.enums.enumGroupContent;
import com.projectt48.T6.enums.enumRefActionGroupSuivi;
import com.projectt48.T6.enums.enumRefReturnDelete;
import com.projectt48.T6.enums.enumTypeGroup;
import com.projectt48.T6.model.modelCity;
import com.projectt48.T6.model.modelConversationRequest;
import com.projectt48.T6.model.modelExtraGroupUser;
import com.projectt48.T6.model.modelGroup;
import com.projectt48.T6.model.modelGroupInvitation;
import com.projectt48.T6.model.modelRequestGroup;
import com.projectt48.T7.chat.GroupExportRequest;
import com.projectt48.T7.chat.GroupExportResult;
import com.projectt48.T7.host.Journal;
import com.projectt48.T7.internal.chat.GroupExportRun;
import com.projectt48.T7.internal.net.reader;
import com.projectt48.T7.internal.net.transport;
import com.projectt48.T7.records.serverResponse;
import com.projectt48.T7.records.conversationOpening;
import com.projectt48.T7.records.followedGroups;
import com.projectt48.T7.records.groupsPage;
import com.projectt48.T7.records.requestOutcome;
import com.projectt48.T7.records.result;
import com.projectt48.T7.records.spaceInfo;
import org.jspecify.annotations.Nullable;

import java.io.OutputStream;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The groups: create them, find them, join them, leave them.
 *
 * <p>The server's vocabulary deserves a translation. A « followed group » is a group a user is attached to; joining
 * and banning go through the same entry point, told apart by an {@link enumRefActionGroupSuivi}. This is why {@link
 * #join} and {@link #ban} exist separately here: the same server call, but two intentions that are better not
 * confused when writing.
 */
public final class groups {

    private final transport transport;

    groups(transport transport) {
        this.transport = transport;
    }

    /**
     * Creates a group.
     *
     * @param idGroup identifier chosen by the client — still the case here, unlike accounts, whose identifier now
     *         comes from the server
     */
    public result<String> create(String idGroup, String idUser, String name, String description,
                                  enumTypeGroup type, @Nullable String img, @Nullable String tags,
                                  long date) {
        return create(idGroup, idUser, name, description, type, img, tags, date, Set.of());
    }

    /**
     * Creates a group that forbids some kinds of content, once and for all (HiF APRES-TESTS.md §3).
     *
     * @param forbidden the kinds the creator forbids; empty forbids nothing. HiF refuses ({@code var}) a set that
     *                  forbids every kind. A HiF older than 2.0.0-beta-15 ignores it and forbids nothing.
     */
    public result<String> create(String idGroup, String idUser, String name, String description,
                                  enumTypeGroup type, @Nullable String img, @Nullable String tags,
                                  long date, Set<enumGroupContent> forbidden) {
        return create(idGroup, idUser, name, description, type, img, tags, date, forbidden, false);
    }

    /**
     * Creates a group, and gives the city where it is created when the creator ticked it (HiF CARTE.md §3.2, off by
     * default): HiF reads it from the address of this call, keeps the city only, and the creator may remove it later
     * but never add it later. HiF keeps no city without the right « contenus complexes » or with the map switched
     * off; the group is still created.
     */
    public result<String> create(String idGroup, String idUser, String name, String description,
                                  enumTypeGroup type, @Nullable String img, @Nullable String tags,
                                  long date, Set<enumGroupContent> forbidden, boolean shareCity) {
        final Map<String, String> parameters = new LinkedHashMap<>();
        parameters.put("idGroup", idGroup);
        parameters.put("idUser", idUser);
        parameters.put("name", name);
        parameters.put("descriptif", description);
        parameters.put("status", type.name());
        parameters.put("img", img);
        parameters.put("tags", tags);
        parameters.put("date", String.valueOf(date));
        final String forbiddenNames = enumGroupContent.join(forbidden);
        if (!forbiddenNames.isEmpty()) parameters.put("forbiddenContent", forbiddenNames);
        if (shareCity) parameters.put("shareCity", "true");

        return returnCode(transport.call("insertGroup", parameters));
    }

    /**
     * @return true if a group already bears this name — names are unique on the server side
     */
    public result<Boolean> nameTaken(String name) {
        final serverResponse response = transport.call("selectGroupExist", Map.of("name", name));
        if (!response.successful()) return result.failure(response.reason());
        return result.success(reader.bool(response.data(), "Exist", "value"));
    }

    /**
     * The public groups, by slices.
     *
     * @param idGroupesDejaRecus the identifiers already displayed, so that the server sends what follows
     */
    public result<List<modelGroup>> list(@Nullable String alreadyReceivedGroupIds) {
        final serverResponse response = transport.call("selectListGroups",
                Map.of("extraIdGroup", alreadyReceivedGroupIds != null ? alreadyReceivedGroupIds : ""));
        if (!response.successful()) return result.failure(response.reason());
        return result.success(reader.list(response.data(), "NameGroup", modelGroup.class));
    }

    /**
     * Every group of one type, page by page, the most followed first (HiF 2.0.0-beta-88, {@code selectGroupPage}).
     * A group just created, which nobody follows yet, comes on the last pages: {@link #mostFollowed} never showed it.
     *
     * @param from  where the page starts: 0, then the {@code next} of the page before
     * @param count how many groups to read, 50 at most (HiF caps it)
     * @return a failure {@code var} for a bad type or bound; a HiF older than 2.0.0-beta-88 does not know the route
     */
    public result<groupsPage> page(enumTypeGroup type, int from, int count) {
        final Map<String, String> parameters = new LinkedHashMap<>();
        parameters.put("typeGroup", type.name());
        parameters.put("from", String.valueOf(from));
        parameters.put("count", String.valueOf(count));
        final serverResponse response = transport.call("selectGroupPage", parameters);
        if (!response.successful()) return result.failure(response.reason());
        return result.success(new groupsPage(
                reader.list(response.data(), "NameGroup", modelGroup.class),
                reader.integer(response.data(), "GroupPage", "next", from),
                reader.bool(response.data(), "GroupPage", "more")));
    }

    /**
     * The busiest groups.
     *
     * @param nombre how many to receive
     */
    public result<List<modelGroup>> mostFollowed(int count) {
        final serverResponse response = transport.call("selectCommonGroup",
                Map.of("nbGroupRecept", String.valueOf(count)));
        if (!response.successful()) return result.failure(response.reason());
        return result.success(reader.list(response.data(), "NameGroup", modelGroup.class));
    }

    /**
     * Searches the groups by identifier, name, tag or creator's name (HiF APRES-TESTS.md §8), the most relevant first,
     * then the most followed; 50 at most.
     *
     * <p>Accents and case do not matter. A private group is found by its exact name only, and then comes with its
     * name, type and creator alone (no description, tags or member count): enough to ask to enter it. The server reads
     * its groups again at most every 30 seconds, so a group created a moment ago may be missing.
     *
     * @param query at least 2 characters (or a whole group identifier), 100 at most
     * @return a failure {@code var} for an empty or too long query; {@code sql} or {@code connexion} when the server
     *         cannot read its groups. A HiF older than 2.0.0-beta-17 does not know the route.
     */
    public result<List<modelGroup>> search(String idUser, String query) {
        return search(idUser, query, null, null);
    }

    /**
     * The advanced search (HiF CARTE.md §3.2): only the groups created in a city, the query then optional; each group
     * found carries its city ({@link modelGroup#getCity()}) when the reader may see it. Private groups never come by
     * their city.
     *
     * @param city    a city of {@link #cities}, {@link #CITY_MINE} for the city of the address of this call, or
     *                {@code null} for no city criterion
     * @param country the country of that city, or {@code null}
     * @return a failure {@code complex} without the right « contenus complexes », {@code disabled} while the map is
     *         switched off, {@code located} when the address gives no city
     */
    public result<List<modelGroup>> search(String idUser, @Nullable String query, @Nullable String city,
                                           @Nullable String country) {
        final Map<String, String> parameters = new LinkedHashMap<>();
        parameters.put("idUser", idUser);
        if (query != null && !query.isBlank()) parameters.put("query", query);
        if (city != null && !city.isBlank()) {
            parameters.put("city", city);
            if (country != null && !country.isBlank()) parameters.put("country", country);
        }
        final serverResponse response = transport.call("searchGroups", parameters);
        if (!response.successful()) return result.failure(response.reason());
        return result.success(reader.list(response.data(), "NameGroup", modelGroup.class));
    }

    /** The value of {@code city} that means « dans ma ville »: the city of the address of the call. */
    public static final String CITY_MINE = "mine";

    /** The cities where the reader can find groups, the most groups first (200 at most). */
    public result<List<modelCity>> cities(String idUser) {
        final serverResponse response = transport.call("selectGroupCities", Map.of("idUser", idUser));
        if (!response.successful()) return result.failure(response.reason());
        return result.success(reader.list(response.data(), "GroupCity", modelCity.class));
    }

    /**
     * The groups a user is attached to.
     */
    public result<followedGroups> followedBy(String idUser) {
        final serverResponse response = transport.call("selectGroupSuivi",
                Map.of("idUserRequest", idUser));
        if (!response.successful()) return result.failure(response.reason());
        return result.success(new followedGroups(
                reader.list(response.data(), "GroupRequest", modelGroup.class),
                reader.list(response.data(), "RequestSuivi", modelRequestGroup.class)));
    }

    /**
     * Enrols a user in a group, or requests their enrolment if the group is private.
     */
    public result<String> join(String idGroup, String idUserJoined, String idUserRequester, long date) {
        return membershipAction(idGroup, idUserJoined, idUserRequester, enumRefActionGroupSuivi.suivi, date);
    }

    /**
     * Bans a user from a group.
     */
    public result<String> ban(String idGroup, String idUserBanned, String idUserRequester, long date) {
        return membershipAction(idGroup, idUserBanned, idUserRequester, enumRefActionGroupSuivi.banned, date);
    }

    /**
     * The same entry point serves all the attachment actions: the flag decides.
     */
    public result<String> membershipAction(String idGroup, String idUserTarget, String idUserRequester,
                                        enumRefActionGroupSuivi action, long date) {
        return membershipAction(idGroup, idUserTarget, idUserRequester, action, date, null);
    }

    /**
     * The same with why, for a ban or a removal: shown to the account concerned (HiF BANNISSEMENTS.md). HiF cuts it to
     * the length its administration set.
     */
    public result<String> membershipAction(String idGroup, String idUserTarget, String idUserRequester,
                                        enumRefActionGroupSuivi action, long date, @Nullable String reason) {
        final Map<String, String> parameters = new LinkedHashMap<>();
        parameters.put("idGroup", idGroup);
        parameters.put("idUserInserted", idUserTarget);
        parameters.put("idUserRequestOrder", idUserRequester);
        parameters.put("request", action.name());
        parameters.put("date", String.valueOf(date));
        if (reason != null && !reason.isBlank()) parameters.put("reason", reason.strip());

        return returnCode(transport.call("insertOrUpdateGroupSuivi", parameters));
    }

    /**
     * Removes a user from a group — voluntary departure.
     */
    public result<String> leave(String idGroup, String idUser, long date) {
        final Map<String, String> parameters = new LinkedHashMap<>();
        parameters.put("idGroup", idGroup);
        parameters.put("idUserRequest", idUser);
        parameters.put("date", String.valueOf(date));

        return returnCode(transport.call("removeGroupSuivi", parameters));
    }

    /**
     * Deletes a group of the caller, with what belongs to it, and purges the files stored for it.
     *
     * <p>Only the creator can: HiF takes the user from the session. This is not {@link #leave}, which
     * only leaves the group. The group, its members' links, its messages (with their edit history and
     * media rows), its tags and the members' real-time keys are removed in one transaction; then the
     * folders {@code ressources_Group_<idGroup>/} of every user are purged in the background, so the
     * files may outlive the answer by a moment. Votes given for its messages are kept (points earned
     * are not taken back), and so are the reports about it.
     *
     * <p>The other members are not told. They keep the group until they reload; their reads of its
     * messages then find nothing and the reads of its files answer 404, which a client must not
     * retry. A client that wants the members to drop the group at once must announce it itself.
     *
     * @return {@link enumRefReturnDelete#ok} when it was deleted, {@link enumRefReturnDelete#notFound}
     *         when there was nothing to delete for this caller (no such group, or not theirs: the
     *         server does not say which); a failure for a missing session, a refused or unreachable
     *         call (reason {@code http-429}: too many deletions, retry later)
     */
    public result<enumRefReturnDelete> delete(String idGroup) {
        return messages.deleteCode(transport.call("deleteGroup", Map.of("idGroup", idGroup)));
    }

    /**
     * Exports groups for the account of the session (HiF EXPORT.md, RGPD): HiF builds a zip of {@code <idGroup>.<format>}
     * files, each the T6 {@code modelGroup} of a group with its messages, updates and raw media links (not the files),
     * and a summary {@code hif-export.<format>}; this call writes it into {@code out} as it arrives. Groups never opened
     * on this device are included: HiF reads them all.
     *
     * <p>Blocking for as long as HiF reads the groups: call it off the main thread. {@code out} is flushed, never closed.
     * Only {@link GroupExportResult.Outcome#DONE} leaves a usable zip; after another outcome the host deletes the file.
     * Every step and failure goes to {@code journal} under the tag {@code T7Export}.
     */
    public GroupExportResult export(GroupExportRequest request, OutputStream out, Journal journal) {
        return GroupExportRun.run(transport, request, out, journal);
    }

    /**
     * How many users are attached to a group.
     */
    public result<Integer> memberCount(String idGroup) {
        final serverResponse response = transport.call("selectNbUserGroupSuivi", Map.of("idGroup", idGroup));
        if (!response.successful()) return result.failure(response.reason());
        return result.success(reader.integer(response.data(), "nbResponse", "nb", 0));
    }

    /**
     * A user's status in a group — followed, banned, pending.
     */
    public result<modelExtraGroupUser> membershipStatus(String idGroup, String idUser) {
        final Map<String, String> parameters = new LinkedHashMap<>();
        parameters.put("idGroup", idGroup);
        parameters.put("idUser", idUser);

        final serverResponse response = transport.call("selectUserSuiviGroupSuivi", parameters);
        if (!response.successful()) return result.failure(response.reason());

        final modelExtraGroupUser status =
                reader.first(response.data(), "StatusResponse", modelExtraGroupUser.class);
        return status != null ? result.success(status) : result.failure(serverResponse.REASON_UNREADABLE);
    }

    /**
     * Opens the conversation of {@code idUser} with {@code idOther} (HiF CONVERSATIONS.md, owner 2026-12-08): HiF
     * creates it and asks the other account, accepts the other's request when there is one, or says where it stands.
     * Free and without reward. A failure {@code disabled} when the administration switched the conversations off.
     */
    public result<conversationOpening> openConversation(String idUser, String idOther) {
        return opening(transport.call("openConversation", Map.of("idUser", idUser, "idOther", idOther)));
    }

    /** Accepts the request of a conversation waiting for {@code idUser}: both accounts become its members. */
    public result<conversationOpening> acceptConversation(String idUser, String idGroup) {
        return answerConversation(idUser, idGroup, "accept");
    }

    /** Refuses the request of a conversation waiting for {@code idUser}; the one who asked is not told. */
    public result<conversationOpening> refuseConversation(String idUser, String idGroup) {
        return answerConversation(idUser, idGroup, "refuse");
    }

    /** Withdraws the request {@code idUser} sent, as if never asked. */
    public result<conversationOpening> withdrawConversation(String idUser, String idGroup) {
        return answerConversation(idUser, idGroup, "withdraw");
    }

    /**
     * The other account of the conversation is in the 13th circle, where it only reads it: {@code idUser} lets it write
     * ({@code open}), or no longer (HiF UNDERGROUND.md §6.4, owner 2026-12-23). It may change its mind at any time; each
     * stay starts locked. The outcome is {@code writingOpened} or {@code writingClosed}; {@code none} when the other
     * account is not, or no longer, in the 13th circle.
     */
    public result<conversationOpening> letWrite(String idUser, String idGroup, boolean open) {
        return answerConversation(idUser, idGroup, open ? "openWriting" : "closeWriting");
    }

    /**
     * The requests of conversations of {@code idUser}: those waiting for its answer, those it sent that wait, and its
     * refused ones while it must still wait ({@code retryAt}). The newest first.
     */
    public result<List<modelConversationRequest>> conversationRequests(String idUser) {
        final serverResponse response = transport.call("selectConversations", Map.of("idUser", idUser));
        if (!response.successful()) return result.failure(response.reason());
        final List<modelConversationRequest> requests = new java.util.ArrayList<>();
        // a state this version does not know arrives as null: such a request is left out
        for (modelConversationRequest one : reader.list(response.data(), "ConversationRequest",
                modelConversationRequest.class)) {
            if (one != null && one.state() != null && one.idGroup() != null) requests.add(one);
        }
        return result.success(requests);
    }

    private result<conversationOpening> answerConversation(String idUser, String idGroup, String answer) {
        return opening(transport.call("answerConversation", Map.of("idUser", idUser, "idGroup", idGroup,
                "answer", answer)));
    }

    private static result<conversationOpening> opening(serverResponse response) {
        if (!response.successful()) return result.failure(response.reason());
        final String outcome = reader.text(response.data(), "Code_Return", "reussite");
        final String idGroup = reader.text(response.data(), "Code_Return", "idGroup");
        if (outcome == null || idGroup == null) return result.failure(serverResponse.REASON_UNREADABLE);
        long retryAt = 0;
        final String retry = reader.text(response.data(), "Code_Return", "retryAt");
        if (retry != null) {
            try {
                retryAt = Long.parseLong(retry.trim());
            } catch (NumberFormatException unreadable) {
                retryAt = 0;
            }
        }
        return result.success(new conversationOpening(outcome, idGroup, retryAt));
    }

    // ---- invitations into groups and personal spaces (HiF SUIVIS-ESPACES.md, owner 2026-12-12)

    /**
     * The creator {@code idUser} invites {@code idTo} into {@code idGroup}; the one invited accepts or refuses. Inviting
     * an account that asked to enter the private group accepts its request ({@code accepted}). After a refusal, the
     * creator waits 7 days ({@code waitRetry}).
     */
    public result<requestOutcome> invite(String idUser, String idGroup, String idTo) {
        return outcomeOf(transport.call("inviteToGroup", Map.of("idUser", idUser, "idGroup", idGroup, "idTo", idTo)));
    }

    /** {@code idUser} accepts the invitation into {@code idGroup}: it enters the group. */
    public result<requestOutcome> acceptInvitation(String idUser, String idGroup) {
        return answerInvitation(idUser, idGroup, idUser, "accept");
    }

    /** {@code idUser} refuses the invitation into {@code idGroup}; the creator is not told. */
    public result<requestOutcome> refuseInvitation(String idUser, String idGroup) {
        return answerInvitation(idUser, idGroup, idUser, "refuse");
    }

    /** The creator {@code idUser} withdraws the invitation it sent to {@code idTo}. */
    public result<requestOutcome> withdrawInvitation(String idUser, String idGroup, String idTo) {
        return answerInvitation(idUser, idGroup, idTo, "withdraw");
    }

    /**
     * The invitations of {@code idUser}: those waiting for its answer, those it sent that wait, and its refused ones
     * while it must still wait ({@code retryAt}). The newest first.
     */
    public result<List<modelGroupInvitation>> invitations(String idUser) {
        final serverResponse response = transport.call("selectGroupInvitations", Map.of("idUser", idUser));
        if (!response.successful()) return result.failure(response.reason());
        final List<modelGroupInvitation> invitations = new java.util.ArrayList<>();
        // a state this version does not know arrives as null: such an invitation is left out
        for (modelGroupInvitation one : reader.list(response.data(), "GroupInvitation", modelGroupInvitation.class)) {
            if (one != null && one.state() != null && one.idGroup() != null) invitations.add(one);
        }
        return result.success(invitations);
    }

    /**
     * The history of the bans of {@code idUser} (HiF BANNISSEMENTS.md, owner 2026-12-23), the newest first: the groups it
     * was banned from or taken out of.
     *
     * @param before the last line already read, 0 for the first page
     */
    public result<List<modelGroupExclusion>> exclusions(String idUser, long before) {
        return exclusions(idUser, "mine", before);
    }

    /** The same for the groups {@code idUser} created, those deleted since included: whom, by whom, why. */
    public result<List<modelGroupExclusion>> exclusionsInOwnGroups(String idUser, long before) {
        return exclusions(idUser, "groups", before);
    }

    private result<List<modelGroupExclusion>> exclusions(String idUser, String scope, long before) {
        final serverResponse response = transport.call("selectGroupExclusions", Map.of("idUser", idUser, "scope", scope,
                "before", String.valueOf(before)));
        if (!response.successful()) return result.failure(response.reason());
        final List<modelGroupExclusion> lines = new java.util.ArrayList<>();
        for (modelGroupExclusion one : reader.list(response.data(), "GroupExclusion", modelGroupExclusion.class)) {
            // a kind this version does not know arrives as null: such a line is left out
            if (one != null && one.kind() != null && one.idGroup() != null) lines.add(one);
        }
        return result.success(lines);
    }

    /**
     * The personal space of {@code idOwner}, seen by {@code idUser}: HiF creates it at the first call (owner,
     * 2026-12-12: every account has one). A failure {@code none} when the owner has no profile on this server.
     */
    public result<spaceInfo> space(String idUser, String idOwner) {
        final serverResponse response = transport.call("selectSpace", Map.of("idUser", idUser, "idOwner", idOwner));
        if (!response.successful()) return result.failure(response.reason());
        final String idGroup = reader.text(response.data(), "Space", "idGroup");
        final String owner = reader.text(response.data(), "Space", "idOwner");
        if (idGroup == null || owner == null) return result.failure(serverResponse.REASON_UNREADABLE);
        final String membership = reader.text(response.data(), "Space", "membership");
        return result.success(new spaceInfo(idGroup, owner, membership == null ? "" : membership,
                reader.bool(response.data(), "Space", "created")));
    }

    private result<requestOutcome> answerInvitation(String idUser, String idGroup, String idTo, String answer) {
        return outcomeOf(transport.call("answerGroupInvitation", Map.of("idUser", idUser, "idGroup", idGroup,
                "idTo", idTo, "answer", answer)));
    }

    /** The answer of a request between two accounts: its outcome and, after a refusal, when to ask again. */
    static result<requestOutcome> outcomeOf(serverResponse response) {
        if (!response.successful()) return result.failure(response.reason());
        final String outcome = reader.text(response.data(), "Code_Return", "reussite");
        if (outcome == null) return result.failure(serverResponse.REASON_UNREADABLE);
        long retryAt = 0;
        final String retry = reader.text(response.data(), "Code_Return", "retryAt");
        if (retry != null) {
            try {
                retryAt = Long.parseLong(retry.trim());
            } catch (NumberFormatException unreadable) {
                retryAt = 0;
            }
        }
        return result.success(new requestOutcome(outcome, retryAt));
    }

    /**
     * Writes return a return code rather than a model: the server says what it did, not what it created.
     */
    private result<String> returnCode(serverResponse response) {
        if (!response.successful()) return result.failure(response.reason());
        final String code = reader.text(response.data(), "Code_Return", "reussite");
        return result.success(code != null ? code : "ok");
    }
}
