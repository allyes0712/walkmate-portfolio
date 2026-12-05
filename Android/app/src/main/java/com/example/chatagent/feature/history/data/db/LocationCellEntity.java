package com.example.chatagent.feature.history.data.db;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

/** Stable 50m spatial cache entry shared by every History that visits the cell. */
@Entity(tableName = "location_cells")
public class LocationCellEntity {
    @PrimaryKey @NonNull public final String cellId;
    public final double latitude;
    public final double longitude;
    @NonNull public final String geocodeStatus;
    @Nullable public final Long geocodedAt;
    @Nullable public final String lastError;
    public final int failureCount;

    public LocationCellEntity(
            @NonNull String cellId,
            double latitude,
            double longitude,
            @NonNull String geocodeStatus,
            @Nullable Long geocodedAt,
            @Nullable String lastError,
            int failureCount
    ) {
        this.cellId = cellId;
        this.latitude = latitude;
        this.longitude = longitude;
        this.geocodeStatus = geocodeStatus;
        this.geocodedAt = geocodedAt;
        this.lastError = lastError;
        this.failureCount = failureCount;
    }
}
