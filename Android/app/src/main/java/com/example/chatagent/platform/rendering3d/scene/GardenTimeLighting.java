package com.example.chatagent.platform.rendering3d.scene;

import com.example.chatagent.platform.rendering3d.engine.FilamentContext;
import com.google.android.filament.IndirectLight;
import com.google.android.filament.LightManager;

/** Matches the sky's local-time dawn (6–7) and dusk (17–19) transitions. */
public final class GardenTimeLighting {
    private float lastHour = Float.NaN;

    public void reset() { lastHour = Float.NaN; }

    public void update(FilamentContext ctx, int main, int fill, IndirectLight environment) {
        float hour = GardenSceneTime.currentHour();
        if (hour == lastHour || environment == null) return;
        lastHour = hour;
        float night, sunset;
        if (hour < 6 || hour >= 19) { night = 1; sunset = 0; }
        else if (hour < 7) { night = 7 - hour; sunset = 0; }
        else if (hour < 17) { night = 0; sunset = 0; }
        else if (hour < 18) { night = 0; sunset = hour - 17; }
        else { night = hour - 18; sunset = 1 - night; }
        float day = 1 - night - sunset;
        LightManager lights = ctx.engine.getLightManager();
        int mainInstance = lights.getInstance(main);
        int fillInstance = lights.getInstance(fill);
        lights.setIntensity(mainInstance, 130000f * (day + 0.75f * sunset + 0.45f * night));
        lights.setColor(mainInstance,
                day + sunset + 0.78f * night,
                0.98f * day + 0.83f * sunset + 0.87f * night,
                0.93f * day + 0.68f * sunset + night);
        lights.setIntensity(fillInstance, 50000f * (day + 0.85f * sunset + 0.70f * night));
        lights.setColor(fillInstance,
                0.92f * day + sunset + 0.78f * night,
                0.96f * day + 0.91f * sunset + 0.87f * night,
                day + 0.83f * sunset + night);
        environment.setIntensity(32000f * (day + 0.85f * sunset + 0.70f * night));
    }
}
