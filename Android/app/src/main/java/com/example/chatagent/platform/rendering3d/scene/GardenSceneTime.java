package com.example.chatagent.platform.rendering3d.scene;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;

/** Offline Korean seasonal sky/lighting schedule; no location or API access is needed. */
public final class GardenSceneTime {
    private static final ZoneId KOREA = ZoneId.of("Asia/Seoul");
    // Approximate mid-month central-Korea times, rounded to five minutes for visual ambience.
    // These are representative presets, not measured nationwide averages or astronomical predictions.
    private static final int[] SUNRISE = {465, 440, 405, 360, 325, 310, 325, 350, 375, 400, 430, 460};
    private static final int[] SUNSET = {1055, 1090, 1120, 1150, 1175, 1195, 1190, 1165, 1120, 1075, 1040, 1035};
    private static volatile Float previewHour;
    private static long cachedSecond = Long.MIN_VALUE;
    private static float cachedPhase;

    private GardenSceneTime() {}

    /** Interpolate between mid-month anchors, including December/January and leap years. */
    public static float[] seasonalMinutes(LocalDate date) {
        LocalDate center = date.withDayOfMonth(15);
        LocalDate before = date.isBefore(center) ? center.minusMonths(1) : center;
        LocalDate after = before.plusMonths(1);
        float fraction = ChronoUnit.DAYS.between(before, date) / (float) ChronoUnit.DAYS.between(before, after);
        int a = before.getMonthValue() - 1, b = after.getMonthValue() - 1;
        return new float[]{
                SUNRISE[a] + (SUNRISE[b] - SUNRISE[a]) * fraction,
                SUNSET[a] + (SUNSET[b] - SUNSET[a]) * fraction
        };
    }

    public static float phaseHour(long now) {
        ZonedDateTime time = Instant.ofEpochMilli(now).atZone(KOREA);
        float minute = time.getHour() * 60f + time.getMinute() + time.getSecond() / 60f;
        float[] times = seasonalMinutes(time.toLocalDate());
        float sunrise = times[0], sunset = times[1];
        float dawn = sunrise - 30f, sunsetStart = sunset - 45f, night = sunset + 30f;
        if (minute < dawn) return 0f;
        if (minute < sunrise) return 6f + (minute - dawn) / 30f;
        if (minute < sunsetStart) return 12f;
        if (minute < sunset) return 17f + (minute - sunsetStart) / 45f;
        if (minute < night) return 18f + (minute - sunset) / 30f;
        return 20f;
    }

    public static void setPreviewHour(Float hour) {
        previewHour = hour != null && Float.isFinite(hour) && hour >= 0 && hour < 24 ? hour : null;
    }

    /** Debug preview uses the shared visual phase timeline, independent of seasonal times. */
    public static float currentHour() {
        Float preview = previewHour;
        if (preview != null) return preview;
        long now = System.currentTimeMillis();
        synchronized (GardenSceneTime.class) {
            if (now / 1000 != cachedSecond) {
                cachedPhase = phaseHour(now);
                cachedSecond = now / 1000;
            }
            return cachedPhase;
        }
    }
}
