package com.example.chatagent.capability.music.data.db;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.Index;

@Entity(
        tableName = "media_analysis_scores",
        primaryKeys = {"analysisId", "scoreType", "classIndex"},
        foreignKeys = @ForeignKey(
                entity = MediaAnalysisRunEntity.class,
                parentColumns = "id",
                childColumns = "analysisId",
                onDelete = ForeignKey.CASCADE
        ),
        indices = {@Index("analysisId")}
)
public class MediaAnalysisScoreEntity {
    @NonNull
    public final String analysisId;
    @NonNull
    public final String scoreType;
    public final int classIndex;
    @NonNull
    public final String label;
    public final float score;

    public MediaAnalysisScoreEntity(
            @NonNull String analysisId,
            @NonNull String scoreType,
            int classIndex,
            @NonNull String label,
            float score
    ) {
        this.analysisId = analysisId;
        this.scoreType = scoreType;
        this.classIndex = classIndex;
        this.label = label;
        this.score = score;
    }
}
