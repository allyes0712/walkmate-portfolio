package com.example.chatagent.capability.music.data.db;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.Index;
import androidx.room.PrimaryKey;

@Entity(
        tableName = "media_tempo_measurements",
        foreignKeys = @ForeignKey(
                entity = MediaTrackEntity.class,
                parentColumns = "id",
                childColumns = "trackId",
                onDelete = ForeignKey.CASCADE
        ),
        indices = {@Index("trackId"), @Index("measuredAtEpochMs")}
)
public class MediaTempoMeasurementEntity {
    @PrimaryKey
    @NonNull
    public final String id;
    @NonNull
    public final String trackId;
    public final long measuredAtEpochMs;
    public final float bpm;
    public final float confidence;
    public final float analyzedSeconds;
    @Nullable
    public final String message;
    @NonNull
    public final String decision;

    public MediaTempoMeasurementEntity(
            @NonNull String id,
            @NonNull String trackId,
            long measuredAtEpochMs,
            float bpm,
            float confidence,
            float analyzedSeconds,
            @Nullable String message,
            @NonNull String decision
    ) {
        this.id = id;
        this.trackId = trackId;
        this.measuredAtEpochMs = measuredAtEpochMs;
        this.bpm = bpm;
        this.confidence = confidence;
        this.analyzedSeconds = analyzedSeconds;
        this.message = message;
        this.decision = decision;
    }
}
