package com.example.chatagent.feature.history.data.db;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.Index;

/** Many-to-many relation: a cell keeps every distinct nearby address Alias. */
@Entity(
        tableName = "location_cell_aliases",
        primaryKeys = {"cellId", "aliasId"},
        foreignKeys = {
                @ForeignKey(entity = LocationCellEntity.class, parentColumns = "cellId", childColumns = "cellId", onDelete = ForeignKey.CASCADE),
                @ForeignKey(entity = LocationAliasEntity.class, parentColumns = "aliasId", childColumns = "aliasId", onDelete = ForeignKey.CASCADE)
        },
        indices = {@Index("cellId"), @Index("aliasId")}
)
public class LocationCellAliasEntity {
    @NonNull public final String cellId;
    @NonNull public final String aliasId;
    public final int rank;
    @NonNull public final String source;

    public LocationCellAliasEntity(@NonNull String cellId, @NonNull String aliasId, int rank, @NonNull String source) {
        this.cellId = cellId;
        this.aliasId = aliasId;
        this.rank = rank;
        this.source = source;
    }
}
