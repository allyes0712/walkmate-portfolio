package com.example.chatagent.capability.music.data.db;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.Index;

@Entity(
        tableName = "media_aggregate_scores",
        primaryKeys = {"trackId", "scoreType", "classIndex"},
        foreignKeys = @ForeignKey(
                entity = MediaTrackEntity.class,
                parentColumns = "id",
                childColumns = "trackId",
                onDelete = ForeignKey.CASCADE
        ),
        indices = {@Index("trackId")}
)
public class MediaAggregateScoreEntity {
    @NonNull
    public final String trackId;
    @NonNull
    public final String scoreType;
    public final int classIndex;
    @NonNull
    public final String label;
    public final float averageScore;
    public final float averageWhenPresent;
    public final int presentCount;
    public final int analysisCount;

    public MediaAggregateScoreEntity(
            @NonNull String trackId,
            @NonNull String scoreType,
            int classIndex,
            @NonNull String label,
            float averageScore,
            float averageWhenPresent,
            int presentCount,
            int analysisCount
    ) {
        this.trackId = trackId;
        this.scoreType = scoreType;
        this.classIndex = classIndex;
        this.label = label;
        this.averageScore = averageScore;
        this.averageWhenPresent = averageWhenPresent;
        this.presentCount = presentCount;
        this.analysisCount = analysisCount;
    }
}
