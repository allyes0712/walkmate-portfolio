package com.example.chatagent.feature.history.data.db;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

@Entity(tableName = "weather_snapshots")
public class WeatherSnapshotEntity {
    @PrimaryKey
    @NonNull
    public final String id;
    @NonNull
    public final String condition;
    public final Float temperature;
    public final Float humidity;
    public final long capturedAt;

    public WeatherSnapshotEntity(@NonNull String id, String condition, Float temperature, Float humidity, long capturedAt) {
        this.id = id;
        this.condition = condition;
        this.temperature = temperature;
        this.humidity = humidity;
        this.capturedAt = capturedAt;
    }
}
