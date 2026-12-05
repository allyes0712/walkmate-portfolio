package com.example.chatagent.capability.music.data.db;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.Index;
import androidx.room.PrimaryKey;

@Entity(
        tableName = "media_analysis_runs",
        foreignKeys = @ForeignKey(
                entity = MediaTrackEntity.class,
                parentColumns = "id",
                childColumns = "trackId",
                onDelete = ForeignKey.CASCADE
        ),
        indices = {@Index("trackId"), @Index("analyzedAtEpochMs")}
)
public class MediaAnalysisRunEntity {
    @PrimaryKey
    @NonNull
    public final String id;
    @NonNull
    public final String trackId;
    public final long analyzedAtEpochMs;
    public final long songElapsedMs;
    @NonNull
    public final String trigger;
    @Nullable
    public final String moodWindow;
    public final float analyzedSeconds;
    public final long analysisTimeMs;
    public final int segmentCount;

    public MediaAnalysisRunEntity(
            @NonNull String id,
            @NonNull String trackId,
            long analyzedAtEpochMs,
            long songElapsedMs,
            @NonNull String trigger,
            @Nullable String moodWindow,
            float analyzedSeconds,
            long analysisTimeMs,
            int segmentCount
    ) {
        this.id = id;
        this.trackId = trackId;
        this.analyzedAtEpochMs = analyzedAtEpochMs;
        this.songElapsedMs = songElapsedMs;
        this.trigger = trigger;
        this.moodWindow = moodWindow;
        this.analyzedSeconds = analyzedSeconds;
        this.analysisTimeMs = analysisTimeMs;
        this.segmentCount = segmentCount;
    }
}
