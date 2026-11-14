package com.projectt48.T7.api;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import com.projectt48.T6.enums.enumAlertType;
import com.projectt48.T6.model.modelAlert;
import com.projectt48.T6.model.modelCircleChange;
import com.projectt48.T6.model.modelEventReminder;
import com.projectt48.T6.model.modelKeyPrivateUser;
import com.projectt48.T6.model.modelSharedPosition;

import org.jspecify.annotations.Nullable;

/**
 * Lit les alertes du canal des alertes ({@code alertWs}) : une alerte n'est lue que si sa signature est celle que donne
 * la clé de son type parmi les clés privées du compte. Une alerte mal signée, d'un autre type ou sans clé ne rend rien.
 */
public final class alerts {

    private static final Gson GSON = new Gson();

    private alerts() {
    }

    /** Vrai si l'alerte est signée avec la clé de son type. */
    public static boolean verified(@Nullable modelAlert alert, @Nullable modelKeyPrivateUser keys) {
        return alert != null && keys != null && alert.type() != null && alert.verifiedWith(keys.alertKey(alert.type()));
    }

    /** Le corps d'une alerte {@code circleChange} vérifiée, {@code null} sinon. */
    public static @Nullable modelCircleChange circleChange(@Nullable modelAlert alert, @Nullable modelKeyPrivateUser keys) {
        if (alert == null || alert.type() != enumAlertType.circleChange || !verified(alert, keys)) return null;
        try {
            return GSON.fromJson(alert.body(), modelCircleChange.class);
        } catch (JsonParseException e) {
            return null;
        }
    }

    /**
     * The body of a verified {@code eventReminder} alert (an event the account answered starts soon, HiF APRES-TESTS.md
     * §1), {@code null} otherwise.
     */
    public static @Nullable modelEventReminder eventReminder(@Nullable modelAlert alert, @Nullable modelKeyPrivateUser keys) {
        return eventBody(alert, keys, enumAlertType.eventReminder);
    }

    /**
     * The body of a verified {@code eventPlace} alert (the account waited for a place in an event and now has it, HiF
     * beta-30), {@code null} otherwise.
     */
    public static @Nullable modelEventReminder eventPlace(@Nullable modelAlert alert, @Nullable modelKeyPrivateUser keys) {
        return eventBody(alert, keys, enumAlertType.eventPlace);
    }

    /**
     * The body of a verified {@code position} alert (a member of a group shares their position, moves, or stops: then
     * {@code stopped}; HiF beta-33), {@code null} otherwise.
     */
    public static @Nullable modelSharedPosition position(@Nullable modelAlert alert, @Nullable modelKeyPrivateUser keys) {
        if (alert == null || alert.type() != enumAlertType.position || !verified(alert, keys)) return null;
        try {
            return GSON.fromJson(alert.body(), modelSharedPosition.class);
        } catch (JsonParseException e) {
            return null;
        }
    }

    private static @Nullable modelEventReminder eventBody(@Nullable modelAlert alert, @Nullable modelKeyPrivateUser keys,
                                                          enumAlertType type) {
        if (alert == null || alert.type() != type || !verified(alert, keys)) return null;
        try {
            return GSON.fromJson(alert.body(), modelEventReminder.class);
        } catch (JsonParseException e) {
            return null;
        }
    }
}
