package com.example.chatagent.feature.history.data.db;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.Index;
import com.example.chatagent.platform.database.HistoryRecordEntity;

/** Spatial hook from a History to slow coverage cells or fast/representative anchors. */
@Entity(
        tableName = "history_location_cells",
        primaryKeys = {"historyId", "cellId", "role"},
        foreignKeys = {
                @ForeignKey(entity = HistoryRecordEntity.class, parentColumns = "id", childColumns = "historyId", onDelete = ForeignKey.CASCADE),
                @ForeignKey(entity = LocationCellEntity.class, parentColumns = "cellId", childColumns = "cellId", onDelete = ForeignKey.CASCADE)
        },
        indices = {@Index("historyId"), @Index("cellId"), @Index(value = {"role", "historyId"})}
)
public class HistoryLocationCellEntity {
    @NonNull public final String historyId;
    @NonNull public final String cellId;
    @NonNull public final String role;
    public final int sequence;
    public final float distanceMeters;

    public HistoryLocationCellEntity(
            @NonNull String historyId,
            @NonNull String cellId,
            @NonNull String role,
            int sequence,
            float distanceMeters
    ) {
        this.historyId = historyId;
        this.cellId = cellId;
        this.role = role;
        this.sequence = sequence;
        this.distanceMeters = distanceMeters;
    }
}
