package com.projectt48.T7.internal.herald;

import com.projectt48.T6.enums.enumAlertType;
import com.projectt48.T6.model.modelAlert;
import com.projectt48.T7.chat.TempleKey;
import com.projectt48.T7.herald.HeraldAlert;
import com.projectt48.T7.herald.HeraldCatalogue;
import org.jspecify.annotations.Nullable;

import java.util.Set;

/** The rules behind {@link HeraldCatalogue} and {@link HeraldAlert#of}. */
public final class HeraldRules {

    private HeraldRules() {
    }

    public static boolean shown(@Nullable enumAlertType type) {
        return type != null && HeraldCatalogue.SHOWN.contains(type);
    }

    public static @Nullable enumAlertType kind(@Nullable String name) {
        if (name == null) return null;
        for (enumAlertType type : enumAlertType.values()) if (type.name().equals(name)) return type;
        return null;
    }

    public static boolean declinable(enumAlertType type) {
        return type.level() == enumAlertType.Level.weak;
    }

    public static boolean receives(enumAlertType type, boolean weakAlerts, Set<String> declined) {
        if (!declinable(type)) return true;
        return weakAlerts && !declined.contains(type.name());
    }

    public static HeraldAlert of(modelAlert alert, @Nullable String server) {
        final String id = alert.id() == null ? "" : alert.id();
        return new HeraldAlert(TempleKey.of(server, id), alert.type().name(), alert.at(),
                alert.body() == null ? "" : alert.body(), false, server);
    }
}
