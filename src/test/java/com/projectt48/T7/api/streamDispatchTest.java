/*
 *
 */
package com.projectt48.T7.api;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.projectt48.T6.enums.enumWs;
import com.projectt48.T6.model.modelDeletedWs;
import com.projectt48.T6.model.modelGroup;
import com.projectt48.T6.model.modelInfoWs;
import com.projectt48.T6.model.modelMessageWs;
import com.projectt48.T7.interfaces.streamListener;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * What the stream hands to the application for the frames the server sends, and in particular the two
 * deletion events and a flag this version does not know. The frames are given already decrypted: the
 * encryption of the vector library is not exercised under the unit-test runner.
 */
public class streamDispatchTest {

    private static final Gson GSON = new Gson();

    private final stream stream = new stream("wss://hif.example.com", null, null);
    private final List<String> calls = new ArrayList<>();
    private modelDeletedWs deleted;
    private enumWs unknownFlag;
    private modelInfoWs unknownHeader;
    private String unknownPayload;
    private Throwable error;

    private final streamListener listener = new streamListener() {
        @Override
        public void onMessageDeleted(modelDeletedWs d) {
            calls.add("messageDeleted");
            deleted = d;
        }

        @Override
        public void onGroupDeleted(modelDeletedWs d) {
            calls.add("groupDeleted");
            deleted = d;
        }

        @Override
        public void onNewGroup(modelGroup groupe) {
            calls.add("newGroup");
        }

        @Override
        public void onMessage(enumWs flag, modelMessageWs message) {
            calls.add("message");
        }

        @Override
        public void onUnknownEvent(enumWs flag, modelInfoWs header, String payload) {
            calls.add("unknown");
            unknownFlag = flag;
            unknownHeader = header;
            unknownPayload = payload;
        }

        @Override
        public void onError(Throwable cause) {
            calls.add("error");
            error = cause;
        }
    };

    private static String header(String flagName) {
        return flagName == null
                ? "{\"codeVersion\":\"c\",\"numberVersion\":\"1\",\"date\":1}"
                : "{\"flag\":\"" + flagName + "\",\"codeVersion\":\"c\",\"numberVersion\":\"1\",\"date\":1}";
    }

    private static String frame(String header, String payload) {
        final JsonArray array = new JsonArray();
        array.add(header);
        if (payload != null) array.add(payload);
        return array.toString();
    }

    private static String deletedPayload(String idGroup, String idMessage) {
        final modelDeletedWs value = new modelDeletedWs();
        value.setIdGroup(idGroup);
        value.setIdMessage(idMessage);
        value.setIdUser("alice");
        value.setDate(1_700_000_000_000L);
        return GSON.toJson(value);
    }

    @Test
    public void anAlertReachesTheApplicationAsTheSignedRecord() {
        final java.util.List<com.projectt48.T6.model.modelAlert> received = new ArrayList<>();
        final streamListener alertsOnly = new streamListener() {
            @Override
            public void onAlert(com.projectt48.T6.model.modelAlert alert) {
                received.add(alert);
            }
        };
        final com.projectt48.T6.model.modelAlert sent = com.projectt48.T6.model.modelAlert.signed("k",
                com.projectt48.T6.enums.enumAlertType.rightsChange, "a1", 5L, "");
        stream.dispatchDecrypted(frame(header("alertWs"), GSON.toJson(sent)), alertsOnly);

        assertEquals(1, received.size());
        assertEquals(sent, received.get(0));
    }

    @Test
    public void anAlertWithoutItsKindIsAnUnknownEvent() {
        stream.dispatchDecrypted(frame(header("alertWs"), "{\"id\":\"a1\"}"), listener);
        stream.dispatchDecrypted(frame(header("alertWs"), null), listener);

        assertEquals(List.of("unknown", "unknown"), calls);
    }

    @Test
    public void aDeletedMessageReachesTheApplicationWithItsIdentifiers() {
        stream.dispatchDecrypted(frame(header("notificationDeleteMessageWs"), deletedPayload("g1", "m1")), listener);

        assertEquals(List.of("messageDeleted"), calls);
        assertEquals("g1", deleted.getIdGroup());
        assertEquals("m1", deleted.getIdMessage());
        assertEquals("alice", deleted.getIdUser());
        assertEquals(Long.valueOf(1_700_000_000_000L), deleted.getDate());
    }

    @Test
    public void aDeletedGroupReachesTheApplicationWithoutAMessageIdentifier() {
        stream.dispatchDecrypted(frame(header("notificationDeleteGroupWs"), deletedPayload("g1", null)), listener);

        assertEquals(List.of("groupDeleted"), calls);
        assertEquals("g1", deleted.getIdGroup());
        assertNull(deleted.getIdMessage());
    }

    @Test
    public void aDeletionWithoutItsPayloadOrItsGroupIsHandedOverAsAnUnknownEvent() {
        stream.dispatchDecrypted(frame(header("notificationDeleteMessageWs"), null), listener);
        stream.dispatchDecrypted(frame(header("notificationDeleteGroupWs"), "{}"), listener);
        stream.dispatchDecrypted(frame(header("notificationDeleteGroupWs"), "null"), listener);

        assertEquals(List.of("unknown", "unknown", "unknown"), calls);
        assertEquals(enumWs.notificationDeleteGroupWs, unknownFlag);
    }

    @Test
    public void aMalformedDeletionPayloadIsAnErrorAndTheStreamGoesOn() {
        stream.dispatchDecrypted(frame(header("notificationDeleteMessageWs"), "not json {"), listener);
        stream.dispatchDecrypted(frame(header("notificationDeleteMessageWs"), deletedPayload("g1", "m1")), listener);

        assertEquals(List.of("error", "messageDeleted"), calls);
        assertNotNull(error);
    }

    @Test
    public void aFlagThisVersionDoesNotKnowIsNotAnError() {
        stream.dispatchDecrypted(frame(header("notificationFromTheFutureWs"), "{\"x\":1}"), listener);

        assertEquals("a newer server event must not look like a corrupted message", List.of("unknown"), calls);
        assertNull(unknownFlag);
        assertEquals("the payload is handed over untouched", "{\"x\":1}", unknownPayload);
        assertNotNull(unknownHeader);
        assertNull(unknownHeader.getFlag());
    }

    @Test
    public void aFrameWithNoFlagAtAllStillIsAnError() {
        stream.dispatchDecrypted(frame(header(null), "{}"), listener);

        assertEquals(List.of("error"), calls);
        assertTrue(error.getMessage().contains("sans drapeau"));
    }

    @Test
    public void theEventsThatAlreadyExistedAreNotAffected() {
        stream.dispatchDecrypted(frame(header("notificationNewGroupWs"), "{\"idGroup\":\"g1\"}"), listener);
        stream.dispatchDecrypted(frame(header("notificationMessageWs"), "{}"), listener);

        assertEquals(List.of("newGroup", "message"), calls);
    }
}
