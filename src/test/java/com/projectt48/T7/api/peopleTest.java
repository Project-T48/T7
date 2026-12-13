package com.projectt48.T7.api;

import com.projectt48.T6.enums.enumRequestState;
import com.projectt48.T6.model.modelFollowRequest;
import com.projectt48.T6.model.modelGroupInvitation;
import com.projectt48.T6.model.modelPersonFound;
import com.projectt48.T7.internal.net.fakeServer;
import com.projectt48.T7.records.requestOutcome;
import com.projectt48.T7.records.result;
import com.projectt48.T7.records.spaceInfo;
import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/** The search of people, following, invitations into groups and personal spaces (HiF SUIVIS-ESPACES.md). */
public class peopleTest {

    private static final String ROW = "{\"idFollower\":\"ana\",\"idFollowed\":\"bob\",\"askedBy\":\"bob\","
            + "\"state\":\"pending\",\"askedAt\":5,\"answeredAt\":0,\"retryAt\":0}";

    @Test
    public void thePeopleFoundAreReadWithWhereTheSearcherStands() {
        final fakeServer server = new fakeServer().answer("searchPeople", fakeServer.ok("\"PersonFound\":["
                + "{\"idUser\":\"bob\",\"name\":\"Bob\",\"photo\":\"p\",\"signature\":\"s\",\"iFollow\":" + ROW.replace("\"ana\",\"idFollowed\":\"bob\"", "\"me\",\"idFollowed\":\"bob\"") + "},"
                + "{\"idUser\":\"cleo\",\"name\":\"Cleo\",\"photo\":\"\",\"signature\":\"\"}]"));
        final people people = new people(server.transport(new fakeServer.memory("t", null)));

        final result<List<modelPersonFound>> found = people.search("me", "bo");

        assertTrue(found.successful());
        assertEquals("bo", server.requests.get(0).form().get("query"));
        assertEquals(2, found.value().size());
        assertEquals(enumRequestState.pending, found.value().get(0).iFollow().state());
        assertNull(found.value().get(1).iFollow());
        assertNull(found.value().get(1).followsMe());
    }

    @Test
    public void askingInvitingAndAnsweringSendTheActionAndTheDirection() {
        final fakeServer server = new fakeServer()
                .answer("follow", fakeServer.ok("\"Code_Return\":[{\"reussite\":\"asked\",\"retryAt\":0}]"))
                .answer("follow", fakeServer.ok("\"Code_Return\":[{\"reussite\":\"waitRetry\",\"retryAt\":99}]"))
                .answer("follow", fakeServer.ok("\"Code_Return\":[{\"reussite\":\"accepted\",\"retryAt\":0}]"))
                .answer("follow", fakeServer.ok("\"Code_Return\":[{\"reussite\":\"ended\",\"retryAt\":0}]"));
        final people people = new people(server.transport(new fakeServer.memory("t", null)));

        final requestOutcome asked = people.askToFollow("ana", "bob").value();
        assertTrue(asked.isWaiting());
        assertEquals("ask", server.requests.get(0).form().get("action"));
        assertFalse(server.requests.get(0).form().containsKey("direction"));

        final requestOutcome waiting = people.inviteToFollow("ana", "bob").value();
        assertEquals("waitRetry", waiting.outcome());
        assertEquals(99, waiting.retryAt());
        assertEquals("invite", server.requests.get(1).form().get("action"));

        // Bob invited Ana to follow him: Ana accepts the row where she is the follower
        final modelFollowRequest row = new modelFollowRequest("ana", "bob", "bob", enumRequestState.pending, 5, 0, 0);
        assertTrue(people.accept("ana", row).value().isDone());
        assertEquals("bob", server.requests.get(2).form().get("idOther"));
        assertEquals("following", server.requests.get(2).form().get("direction"));

        // Bob removes Ana from his followers
        people.end("bob", row);
        assertEquals("ana", server.requests.get(3).form().get("idOther"));
        assertEquals("follower", server.requests.get(3).form().get("direction"));
        assertEquals("end", server.requests.get(3).form().get("action"));
    }

    @Test
    public void aRefusalOfAegisIsBusyWithItsRetryAt() {
        final fakeServer server = new fakeServer()
                .answer("follow", fakeServer.ok("\"Code_Return\":[{\"reussite\":\"busy\",\"retryAt\":1234}]"))
                .answer("searchPeople", fakeServer.refused(com.projectt48.T7.records.serverResponse.REASON_BUSY));
        final people people = new people(server.transport(new fakeServer.memory("t", null)));

        final requestOutcome busy = people.askToFollow("ana", "bob").value();
        assertTrue(busy.isBusy());
        assertFalse(busy.isWaiting());
        assertEquals(1234, busy.retryAt());

        final result<List<modelPersonFound>> found = people.search("ana", "bo");
        assertFalse(found.successful());
        assertEquals("busy", found.reason());
    }

    @Test
    public void theFollowsAreSortedIntoFollowingAndFollowers() {
        final fakeServer server = new fakeServer().answer("selectFollows", fakeServer.ok("\"FollowRequest\":["
                + "{\"idFollower\":\"ana\",\"idFollowed\":\"bob\",\"askedBy\":\"ana\",\"state\":\"accepted\"},"
                + "{\"idFollower\":\"cleo\",\"idFollowed\":\"ana\",\"askedBy\":\"cleo\",\"state\":\"accepted\"},"
                + "{\"idFollower\":\"dan\",\"idFollowed\":\"ana\",\"askedBy\":\"dan\",\"state\":\"pending\"},"
                + "{\"idFollower\":\"eve\",\"idFollowed\":\"ana\",\"askedBy\":\"eve\",\"state\":\"tomorrow\"}]"));
        final people people = new people(server.transport(new fakeServer.memory("t", null)));

        final List<modelFollowRequest> rows = people.follows("ana").value();

        assertEquals("a state this version does not know is left out", 3, rows.size());
        assertEquals(List.of("bob"), people.following("ana", rows));
        assertEquals(List.of("cleo"), people.followers("ana", rows));
        assertEquals("dan", rows.get(2).idFollower());
        assertEquals("ana", rows.get(2).answeredBy());
    }

    @Test
    public void invitationsAndTheSpaceAreReadAndAnswered() {
        final fakeServer server = new fakeServer()
                .answer("inviteToGroup", fakeServer.ok("\"Code_Return\":[{\"reussite\":\"invited\",\"retryAt\":0}]"))
                .answer("answerGroupInvitation", fakeServer.ok("\"Code_Return\":[{\"reussite\":\"accepted\"}]"))
                .answer("answerGroupInvitation", fakeServer.ok("\"Code_Return\":[{\"reussite\":\"withdrawn\"}]"))
                .answer("selectGroupInvitations", fakeServer.ok("\"GroupInvitation\":[{\"idGroup\":\"g1\","
                        + "\"groupName\":\"Vélo\",\"typeGroup\":\"Private\",\"idFrom\":\"ana\",\"idTo\":\"bob\","
                        + "\"state\":\"pending\",\"askedAt\":5}]"))
                .answer("selectSpace", fakeServer.ok("\"Space\":[{\"idGroup\":\"sp-1\",\"idOwner\":\"ana\","
                        + "\"membership\":\"request\",\"created\":true}]"));
        final groups groups = new groups(server.transport(new fakeServer.memory("t", null)));

        assertTrue(groups.invite("ana", "g1", "bob").value().isWaiting());
        assertEquals("bob", server.requests.get(0).form().get("idTo"));

        assertTrue(groups.acceptInvitation("bob", "g1").value().isDone());
        assertEquals("bob", server.requests.get(1).form().get("idTo"));
        assertEquals("accept", server.requests.get(1).form().get("answer"));

        groups.withdrawInvitation("ana", "g1", "bob");
        assertEquals("bob", server.requests.get(2).form().get("idTo"));
        assertEquals("withdraw", server.requests.get(2).form().get("answer"));

        final List<modelGroupInvitation> invitations = groups.invitations("bob").value();
        assertEquals("Vélo", invitations.get(0).groupName());
        assertEquals(enumRequestState.pending, invitations.get(0).state());

        final spaceInfo space = groups.space("bob", "ana").value();
        assertEquals("sp-1", space.idGroup());
        assertTrue(space.created());
        assertTrue(space.isAsking());
        assertFalse(space.isMember());
    }

    @Test
    public void aSpaceOfAnUnknownAccountKeepsItsReason() {
        final fakeServer server = new fakeServer().answer("selectSpace", fakeServer.refused("none"));
        final groups groups = new groups(server.transport(new fakeServer.memory("t", null)));

        final result<spaceInfo> space = groups.space("bob", "ghost");

        assertFalse(space.successful());
        assertEquals("none", space.reason());
    }
}
