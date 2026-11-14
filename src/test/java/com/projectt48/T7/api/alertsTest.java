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

        keys.getAlertKeys().put(enumAlertType.eventPlace.name(), "kp");
        final modelAlert place = modelAlert.signed("kp", enumAlertType.eventPlace, "a7", 1L,
                "{\"idEvent\":\"e2\",\"idGroup\":\"g1\",\"title\":\"Picnic\",\"startsAt\":1}");
        assertEquals("e2", alerts.eventPlace(place, keys).idEvent());
        assertNull("a place is not a reminder", alerts.eventReminder(place, keys));
        assertEquals(enumAlertType.Level.weak, enumAlertType.eventPlace.level());
    }

    @Test
    public void aPositionIsReadOnlyWhenSignedWithItsKey() {
        final modelKeyPrivateUser keys = keys("kc", "kr");
        keys.getAlertKeys().put(enumAlertType.position.name(), "kpos");
        final modelAlert alert = modelAlert.signed("kpos", enumAlertType.position, "a8", 1L,
                "{\"idGroup\":\"g1\",\"idUser\":\"ana\",\"latitude\":48.85,\"longitude\":2.35,\"accuracy\":10.0,"
                        + "\"at\":1,\"until\":3600001,\"mode\":\"once\",\"stopped\":false}");
        final com.projectt48.T6.model.modelSharedPosition position = alerts.position(alert, keys);
        assertEquals("ana", position.idUser());
        assertEquals(48.85, position.latitude(), 1e-9);
        assertTrue(position.shownAt(2L));
        assertNull("signed with another key", alerts.position(modelAlert.signed("other", enumAlertType.position, "a9", 1L,
                "{}"), keys));
        assertEquals(enumAlertType.Level.weak, enumAlertType.position.level());
    }
}
