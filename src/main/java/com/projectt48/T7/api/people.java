package com.projectt48.T7.api;

import com.projectt48.T6.enums.enumRequestState;
import com.projectt48.T6.model.modelFollowRequest;
import com.projectt48.T6.model.modelPersonFound;
import com.projectt48.T7.internal.net.reader;
import com.projectt48.T7.internal.net.transport;
import com.projectt48.T7.records.requestOutcome;
import com.projectt48.T7.records.result;
import com.projectt48.T7.records.serverResponse;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The people of a HiF (HiF SUIVIS-ESPACES.md, owner 2026-12-12): find them, and follow them.
 *
 * <p>Following goes one way: an account follows another to be told of its new groups. It always asks the other
 * account: one asks to follow, or invites the other to follow them; the other accepts or refuses. After a refusal the
 * same account waits 7 days. Either account ends an accepted follow.
 */
public final class people {

    private final transport transport;

    people(transport transport) {
        this.transport = transport;
    }

    /**
     * The accounts of this HiF found by their name or their identifier, with where {@code idUser} stands with each one
     * ({@code iFollow}, {@code followsMe}). At most 50; a query shorter than 2 characters finds only an exact
     * identifier. An account hidden from the search is found by its exact identifier only.
     */
    public result<List<modelPersonFound>> search(String idUser, String query) {
        final serverResponse response = transport.call("searchPeople", Map.of("idUser", idUser, "query", query));
        if (!response.successful()) return result.failure(response.reason());
        final List<modelPersonFound> found = new ArrayList<>();
        for (modelPersonFound one : reader.list(response.data(), "PersonFound", modelPersonFound.class)) {
            if (one != null && one.idUser() != null) found.add(one);
        }
        return result.success(found);
    }

    /** {@code idUser} asks to follow {@code idOther}. */
    public result<requestOutcome> askToFollow(String idUser, String idOther) {
        return follow(idUser, idOther, "ask", null);
    }

    /** {@code idUser} invites {@code idOther} to follow it. */
    public result<requestOutcome> inviteToFollow(String idUser, String idOther) {
        return follow(idUser, idOther, "invite", null);
    }

    /** {@code idUser} accepts the request {@code row} waiting for it. */
    public result<requestOutcome> accept(String idUser, modelFollowRequest row) {
        return answer(idUser, row, "accept");
    }

    /** {@code idUser} refuses the request {@code row} waiting for it; the one who asked is not told. */
    public result<requestOutcome> refuse(String idUser, modelFollowRequest row) {
        return answer(idUser, row, "refuse");
    }

    /** {@code idUser} withdraws the request {@code row} it sent. */
    public result<requestOutcome> withdraw(String idUser, modelFollowRequest row) {
        return answer(idUser, row, "withdraw");
    }

    /** {@code idUser} ends the accepted follow {@code row}: stops following, or removes the follower. */
    public result<requestOutcome> end(String idUser, modelFollowRequest row) {
        return answer(idUser, row, "end");
    }

    /**
     * The follows of {@code idUser}: whom it follows and who follows it, the requests that wait in both directions,
     * and its refused requests while it must still wait ({@code retryAt}). The newest first.
     */
    public result<List<modelFollowRequest>> follows(String idUser) {
        final serverResponse response = transport.call("selectFollows", Map.of("idUser", idUser));
        if (!response.successful()) return result.failure(response.reason());
        final List<modelFollowRequest> rows = new ArrayList<>();
        // a state this version does not know arrives as null: such a row is left out
        for (modelFollowRequest one : reader.list(response.data(), "FollowRequest", modelFollowRequest.class)) {
            if (one != null && one.state() != null && one.idFollower() != null && one.idFollowed() != null) rows.add(one);
        }
        return result.success(rows);
    }

    /** The accounts {@code idUser} follows, the follow accepted, read from {@code rows}. */
    public static List<String> following(String idUser, List<modelFollowRequest> rows) {
        final List<String> ids = new ArrayList<>();
        for (modelFollowRequest row : rows) {
            if (row.state() == enumRequestState.accepted && idUser.equals(row.idFollower())) ids.add(row.idFollowed());
        }
        return ids;
    }

    /** The accounts that follow {@code idUser}, the follow accepted, read from {@code rows}. */
    public static List<String> followers(String idUser, List<modelFollowRequest> rows) {
        final List<String> ids = new ArrayList<>();
        for (modelFollowRequest row : rows) {
            if (row.state() == enumRequestState.accepted && idUser.equals(row.idFollowed())) ids.add(row.idFollower());
        }
        return ids;
    }

    private result<requestOutcome> answer(String idUser, modelFollowRequest row, String action) {
        final boolean iFollow = idUser.equals(row.idFollower());
        final String other = iFollow ? row.idFollowed() : row.idFollower();
        return follow(idUser, other, action, iFollow ? "following" : "follower");
    }

    private result<requestOutcome> follow(String idUser, String idOther, String action, String direction) {
        final Map<String, String> parameters = new LinkedHashMap<>();
        parameters.put("idUser", idUser);
        parameters.put("idOther", idOther);
        parameters.put("action", action);
        if (direction != null) parameters.put("direction", direction);
        return groups.outcomeOf(transport.call("follow", parameters));
    }
}
