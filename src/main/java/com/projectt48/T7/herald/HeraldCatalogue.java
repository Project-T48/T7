package com.projectt48.T7.herald;

import com.projectt48.T6.enums.enumAlertType;
import com.projectt48.T7.internal.herald.HeraldRules;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Set;

/**
 * Which kinds of alert of the Herald the inbox shows, in the order of its pages, and which ones a person may decline.
 *
 * <p>The inbox shows the kinds a person reads (HiF keeps the same ones, {@code ws/AlertHistory.KEPT}); the technical
 * ones ({@code circleChange}, {@code rightsChange}) only refresh what the client holds and get no page. A page appears
 * the first time an alert of its kind is filed: a new kind gets its page when it is added here and its first alert
 * arrives.
 *
 * <p>T8 {@code AlertCatalogue} before phase 2 of HiF T8-VERS-T7.md.
 */
public interface HeraldCatalogue {

    /** The kinds shown, in the order of their pages. */
    List<enumAlertType> SHOWN = List.of(
            enumAlertType.eventRequest, enumAlertType.eventDecision, enumAlertType.eventReminder,
            enumAlertType.maintenance, enumAlertType.groupDeleted,
            // the new groups of the accounts followed (HiF SUIVIS-ESPACES.md S4); the requests to follow and the
            // invitations are shown in Groupes > Demandes, as the conversations
            enumAlertType.followedGroup);

    static boolean shown(@Nullable enumAlertType type) {
        return HeraldRules.shown(type);
    }

    /** The kind of this name, {@code null} for a name this version does not know. */
    static @Nullable enumAlertType kind(@Nullable String name) {
        return HeraldRules.kind(name);
    }

    /** A Weak kind can be declined, page by page; a Strong one always comes. */
    static boolean declinable(enumAlertType type) {
        return HeraldRules.declinable(type);
    }

    /**
     * Whether this session receives the kind: a Strong one always; a Weak one when the global setting « Recevoir les
     * alertes faibles » is on and its page did not decline it.
     */
    static boolean receives(enumAlertType type, boolean weakAlerts, Set<String> declined) {
        return HeraldRules.receives(type, weakAlerts, declined);
    }
}
