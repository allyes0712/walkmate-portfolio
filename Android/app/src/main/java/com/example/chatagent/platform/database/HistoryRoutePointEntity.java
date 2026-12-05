package com.example.chatagent.platform.database;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.Index;
@Entity(tableName="history_route_points", primaryKeys={"historyId","position"}, foreignKeys=@ForeignKey(entity=HistoryRecordEntity.class,parentColumns="id",childColumns="historyId",onDelete=ForeignKey.CASCADE), indices={@Index("historyId")})
public class HistoryRoutePointEntity {
    @NonNull public final String historyId;
     public final int position;
     public final double latitude;
     public final double longitude;
    @Nullable public final Long recordedAtEpochMs;
    @Nullable public final Long elapsedRealtimeMs;
    @Nullable public final Float speedMps;
    @Nullable public final Float accuracyMeters;
    public HistoryRoutePointEntity(@NonNull String historyId, int position, double latitude, double longitude, @Nullable Long recordedAtEpochMs, @Nullable Long elapsedRealtimeMs, @Nullable Float speedMps, @Nullable Float accuracyMeters) {
        this.historyId = historyId;
        this.position = position;
        this.latitude = latitude;
        this.longitude = longitude;
        this.recordedAtEpochMs = recordedAtEpochMs;
        this.elapsedRealtimeMs = elapsedRealtimeMs;
        this.speedMps = speedMps;
        this.accuracyMeters = accuracyMeters;
    }
}
