package com.example.chatagent.platform.database;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.Index;

@Entity(tableName="history_sub_routes", primaryKeys={"historyId","position"},
    foreignKeys=@ForeignKey(entity=HistoryRecordEntity.class,parentColumns="id",childColumns="historyId",onDelete=ForeignKey.CASCADE),
    indices={@Index("historyId")})
public class HistorySubRouteEntity {
    @NonNull public final String historyId;
    public final int position;
    @NonNull public final String speedRegime;
    public final double startPosition;
    public final double endPosition;
    public final long startEpochMs;
    public final long endEpochMs;
    public final int windowCount;
    public final int sparseWindowCount;
    @NonNull public final String classificationSource;

    public HistorySubRouteEntity(@NonNull String historyId, int position, @NonNull String speedRegime,
        double startPosition, double endPosition, long startEpochMs, long endEpochMs,
        int windowCount, int sparseWindowCount, @NonNull String classificationSource) {
        this.historyId=historyId; this.position=position; this.speedRegime=speedRegime;
        this.startPosition=startPosition; this.endPosition=endPosition;
        this.startEpochMs=startEpochMs; this.endEpochMs=endEpochMs;
        this.windowCount=windowCount; this.sparseWindowCount=sparseWindowCount;
        this.classificationSource=classificationSource;
    }
}
