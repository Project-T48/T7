package com.projectt48.T7.internal.herald;

import com.projectt48.T6.enums.enumAlertType;
import com.projectt48.T7.herald.HeraldCatalogue;

import org.junit.Test;

import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * Which kinds get a page, and the rule a page's switch follows (T8 {@code AlertCatalogueTest} before phase 2 of HiF
 * T8-VERS-T7.md).
 */
public class HeraldCatalogueTest {

    @Test
    public void theKindsAPersonReadsHaveAPageTheTechnicalOnesNone() {
        for (enumAlertType type : enumAlertType.values()) {
            final boolean technical = type == enumAlertType.circleChange || type == enumAlertType.rightsChange;
            // a request to talk is shown in Groupes > Demandes, not in the inbox (HiF CONVERSATIONS.md, owner 2026-12-08)
            final boolean elsewhere = type == enumAlertType.conversationRequest
                    // so are the requests to follow and the invitations into groups (HiF SUIVIS-ESPACES.md)
                    || type == enumAlertType.followRequest || type == enumAlertType.groupInvitation;
            assertEquals(type.name(), !technical && !elsewhere, HeraldCatalogue.shown(type));
        }
        assertFalse(HeraldCatalogue.shown(null));
    }

    @Test
    public void aNameThisVersionDoesNotKnowIsNoKind() {
        assertEquals(enumAlertType.maintenance, HeraldCatalogue.kind("maintenance"));
        assertNull(HeraldCatalogue.kind("tomorrowsKind"));
        assertNull(HeraldCatalogue.kind(null));
    }

    @Test
    public void aStrongKindAlwaysComes() {
        assertFalse(HeraldCatalogue.declinable(enumAlertType.maintenance));
        assertTrue(HeraldCatalogue.receives(enumAlertType.maintenance, false, Set.of("maintenance")));
    }

    @Test
    public void aWeakKindComesWhenTheGlobalSettingIsOnAndItsPageDidNotDeclineIt() {
        final enumAlertType reminder = enumAlertType.eventReminder;
        assertTrue(HeraldCatalogue.declinable(reminder));
        assertTrue(HeraldCatalogue.receives(reminder, true, Set.of()));
        assertFalse(HeraldCatalogue.receives(reminder, true, Set.of("eventReminder")));
        assertFalse(HeraldCatalogue.receives(reminder, false, Set.of()));
        // another page's choice does not touch it
        assertTrue(HeraldCatalogue.receives(reminder, true, Set.of("eventRequest")));
    }
}
