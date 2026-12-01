package com.projectt48.T7.api;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.projectt48.T6.enums.enumAlertType;
import com.projectt48.T6.model.modelAlert;
import com.projectt48.T6.model.modelCircleChange;
import com.projectt48.T6.model.modelKeyPrivateUser;

import org.junit.Test;

import java.util.HashMap;

/**
 * An alert is read only when signed with the key of its kind. The signature is checked against a value computed apart
 * (Python {@code hmac}, SHA-256, Base64 URL without padding), so that HiF and the clients agree on the algorithm.
 */
public class alertsTest {

    private static modelKeyPrivateUser keys(String circleKey, String rightsKey) {
        final modelKeyPrivateUser keys = new modelKeyPrivateUser();
        final HashMap<String, String> map = new HashMap<>();
        map.put(enumAlertType.circleChange.name(), circleKey);
        map.put(enumAlertType.rightsChange.name(), rightsKey);
        keys.setAlertKeys(map);
        return keys;
    }

    @Test
    public void theSignatureIsTheAgreedHmac() {
        final modelAlert alert = modelAlert.signed("k3y-of-the-kind", enumAlertType.circleChange, "alert-1",
                1762646400000L, "{\"changes\":[]}");
        assertEquals("NlFDqB90itUJRVOayBe1_XHGmrWXAZ-M39HS_Ggu2hY", alert.signature());
    }

    @Test
    public void aCircleChangeIsReadWithTheKeyOfItsKindOnly() {
        final modelAlert alert = modelAlert.signed("kc", enumAlertType.circleChange, "a1", 1L,
                "{\"changes\":[{\"idUser\":\"ada\",\"idCircle\":\"esZ6eR29\",\"timeDisplay\":14400000}]}");

        final modelCircleChange change = alerts.circleChange(alert, keys("kc", "kr"));
        assertEquals("ada", change.changes().get(0).idUser());
        assertEquals(14400000L, change.changes().get(0).timeDisplay());

        assertNull("signed with the key of another kind", alerts.circleChange(alert, keys("kr", "kc")));
        assertNull("no keys", alerts.circleChange(alert, null));
        assertNull("another kind", alerts.circleChange(modelAlert.signed("kr", enumAlertType.rightsChange, "a2", 1L, ""),
                keys("kc", "kr")));
    }

    @Test
    public void aRightsChangeIsVerifiedWithItsOwnKey() {
        final modelAlert alert = modelAlert.signed("kr", enumAlertType.rightsChange, "a3", 1L, "");
        assertTrue(alerts.verified(alert, keys("kc", "kr")));
        assertFalse(alerts.verified(alert, keys("kr", "kc")));
    }

    @Test
    public void everyKindHasALevel() {
        assertEquals(enumAlertType.Level.weak, enumAlertType.circleChange.level());
        assertEquals(enumAlertType.Level.strong, enumAlertType.rightsChange.level());
        assertEquals("a reminder may be declined", enumAlertType.Level.weak, enumAlertType.eventReminder.level());
    }

    @Test
    public void anEventReminderIsReadWithTheKeyOfItsKind() {
        final modelKeyPrivateUser keys = keys("kc", "kr");
        keys.getAlertKeys().put(enumAlertType.eventReminder.name(), "ke");
        final modelAlert alert = modelAlert.signed("ke", enumAlertType.eventReminder, "a4", 1L,
                "{\"idEvent\":\"e1\",\"idGroup\":\"g1\",\"title\":\"Picnic\",\"startsAt\":1800000000000}");

        final com.projectt48.T6.model.modelEventReminder reminder = alerts.eventReminder(alert, keys);
        assertEquals("e1", reminder.idEvent());
        assertEquals("Picnic", reminder.title());
        assertEquals(1_800_000_000_000L, reminder.startsAt());
        assertNull("signed with another key", alerts.eventReminder(modelAlert.signed("kc", enumAlertType.eventReminder,
                "a5", 1L, "{}"), keys));
        assertNull("another kind", alerts.eventReminder(modelAlert.signed("kc", enumAlertType.circleChange, "a6", 1L,
                "{}"), keys));

    }

    @Test
    public void aRegistrationRequestAndItsDecisionAreReadWithTheKeysOfTheirKinds() {
        final modelKeyPrivateUser keys = keys("kc", "kr");
        keys.getAlertKeys().put(enumAlertType.eventRequest.name(), "kq");
        keys.getAlertKeys().put(enumAlertType.eventDecision.name(), "kd");
        final modelAlert request = modelAlert.signed("kq", enumAlertType.eventRequest, "a7", 1L,
                "{\"idEvent\":\"e2\",\"idGroup\":\"g1\",\"title\":\"Picnic\",\"startsAt\":1,\"idUser\":\"bob\","
                        + "\"state\":\"requested\"}");
        final com.projectt48.T6.model.modelEventRequest asked = alerts.eventRequest(request, keys);
        assertEquals("e2", asked.idEvent());
        assertEquals("bob", asked.idUser());
        assertEquals(com.projectt48.T6.enums.enumEventRegistration.requested, asked.state());
        assertNull("a request is not a decision", alerts.eventDecision(request, keys));
        assertNull("a request is not a reminder", alerts.eventReminder(request, keys));

        final modelAlert decision = modelAlert.signed("kd", enumAlertType.eventDecision, "a8", 1L,
                "{\"idEvent\":\"e2\",\"idGroup\":\"g1\",\"title\":\"Picnic\",\"startsAt\":1,\"idUser\":\"bob\","
                        + "\"state\":\"accepted\"}");
        assertEquals(com.projectt48.T6.enums.enumEventRegistration.accepted, alerts.eventDecision(decision, keys).state());
        assertNull("signed with the key of another kind", alerts.eventDecision(modelAlert.signed("kq",
                enumAlertType.eventDecision, "a9", 1L, "{}"), keys));
        assertEquals(enumAlertType.Level.weak, enumAlertType.eventRequest.level());
        assertEquals(enumAlertType.Level.weak, enumAlertType.eventDecision.level());
    }
    @Test
    public void aMaintenanceIsReadWithTheKeyOfItsKind() {
        final modelKeyPrivateUser keys = keys("kc", "kr");
        keys.getAlertKeys().put(enumAlertType.maintenance.name(), "km");
        final modelAlert alert = modelAlert.signed("km", enumAlertType.maintenance, "a10", 1L,
                "{\"startsAt\":1800000000000,\"endsAt\":1800003600000}");

        final com.projectt48.T6.model.modelMaintenance notice = alerts.maintenance(alert, keys);
        assertEquals(1_800_000_000_000L, notice.startsAt());
        assertEquals(1_800_003_600_000L, notice.endsAt());
        assertFalse(notice.calledOff());
        assertTrue(alerts.maintenance(modelAlert.signed("km", enumAlertType.maintenance, "a11", 1L,
                "{\"startsAt\":0,\"endsAt\":0}"), keys).calledOff());
        assertNull("signed with another key", alerts.maintenance(modelAlert.signed("kc", enumAlertType.maintenance,
                "a12", 1L, "{}"), keys));
        assertEquals("a maintenance cannot be declined", enumAlertType.Level.strong, enumAlertType.maintenance.level());
    }

    @Test
    public void aDeletedGroupIsReadWithTheKeyOfItsKind() {
        final modelKeyPrivateUser keys = keys("kc", "kr");
        keys.getAlertKeys().put(enumAlertType.groupDeleted.name(), "kg");
        final modelAlert alert = modelAlert.signed("kg", enumAlertType.groupDeleted, "a13", 1L,
                "{\"idGroup\":\"g1\",\"name\":\"Les jardins\",\"idCreator\":\"alice\",\"deletedAt\":42}");

        final com.projectt48.T6.model.modelGroupDeleted deleted = alerts.groupDeleted(alert, keys);
        assertEquals("g1", deleted.idGroup());
        assertEquals("Les jardins", deleted.name());
        assertEquals("alice", deleted.idCreator());
        assertEquals(42L, deleted.deletedAt());
        assertNull("signed with another key", alerts.groupDeleted(modelAlert.signed("kc", enumAlertType.groupDeleted,
                "a14", 1L, "{}"), keys));
        assertNull("another kind", alerts.groupDeleted(modelAlert.signed("kg", enumAlertType.maintenance, "a15", 1L,
                "{}"), keys));
        assertEquals("a deleted group can be declined", enumAlertType.Level.weak, enumAlertType.groupDeleted.level());
        assertTrue(com.projectt48.T7.herald.HeraldCatalogue.shown(enumAlertType.groupDeleted));
    }
}
