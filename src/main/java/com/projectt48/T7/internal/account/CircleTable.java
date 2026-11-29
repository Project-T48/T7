package com.projectt48.T7.internal.account;

import com.projectt48.T6.model.modelCircle;
import com.projectt48.T6.model.modelCircleRights;
import com.projectt48.T6.model.modelUserWs;
import com.projectt48.T7.account.CircleRule;
import com.projectt48.T7.account.MediaKind;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** The {@link CircleRule}. */
public final class CircleTable implements CircleRule {

    private static final long MEGABYTE = 1024L * 1024L;

    private final @Nullable modelUserWs profile;
    private final @Nullable modelCircleRights rights;
    private final List<modelCircle> circles;

    public CircleTable(@Nullable modelUserWs profile, @Nullable List<modelCircle> circles,
                       @Nullable modelCircleRights rights) {
        this.profile = profile;
        this.circles = circles != null ? circles : new ArrayList<>();
        this.rights = rights;
    }

    public static long mediaDurationLimitMinutes(long displayMs) {
        return Math.max(0L, displayMs) / 3_600_000L;
    }

    public static long videoDurationMinutes(long durationMs) {
        return (Math.max(0L, durationMs) + 59_999L) / 60_000L;
    }

    public static long imageSizeMegabytes(long bytes) {
        return (Math.max(0L, bytes) + MEGABYTE - 1) / MEGABYTE;
    }

    /** The circle held according to HiF, {@code null} while it did not say. */
    private @Nullable String idCircleHeld() {
        if (rights != null && notEmpty(rights.idCircle())) return rights.idCircle();
        if (profile != null && notEmpty(profile.getIdCircle())) return profile.getIdCircle();
        return null;
    }

    private static boolean notEmpty(@Nullable String value) {
        return value != null && !value.isEmpty();
    }

    @Override
    public boolean isResolved() {
        return actualCircle() != null;
    }

    @Override
    public @Nullable modelCircle circle(@Nullable String idCircle) {
        if (idCircle == null) return null;
        for (modelCircle circle : circles) {
            if (circle != null && idCircle.equals(circle.getIdCircle())) return circle;
        }
        return null;
    }

    @Override
    public @Nullable modelCircle actualCircle() {
        return circle(idCircleHeld());
    }

    @Override
    public int lawLevel() {
        if (rights != null) return rights.lawLevel();
        final @Nullable modelCircle circle = actualCircle();
        return circle != null ? circle.getLawLevel() : 0;
    }

    @Override
    public long timeDisplay() {
        if (rights != null) return rights.timeDisplay();
        return profile != null ? profile.getTimeDisplay() : 0;
    }

    @Override
    public int sizeMegabytes() {
        return rights != null ? rights.sizeExtraUser() : 0;
    }

    @Override
    public long sizeBytes() {
        return sizeMegabytes() * MEGABYTE;
    }

    @Override
    public long mediaDurationMinutes() {
        return mediaDurationLimitMinutes(timeDisplay());
    }

    @Override
    public int mediaCount() {
        return rights != null ? rights.numberExtraUser() : 0;
    }

    @Override
    public int conversationMembers() {
        return rights != null ? rights.numberUserConvers() : 0;
    }

    @Override
    public boolean grants(MediaKind kind, boolean whenUnknown) {
        if (rights == null) return whenUnknown;
        return rights.grants(kind.right());
    }
}
