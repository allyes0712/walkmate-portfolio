package com.example.chatagent.feature.history.data.db;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

/** One normalized address/feature token returned by the platform geocoder. */
@Entity(
        tableName = "location_aliases",
        indices = {@Index(value = {"normalizedText"}), @Index(value = {"displayText"})}
)
public class LocationAliasEntity {
    @PrimaryKey @NonNull public final String aliasId;
    @NonNull public final String displayText;
    @NonNull public final String normalizedText;
    @NonNull public final String aliasType;
    @NonNull public final String source;

    public LocationAliasEntity(
            @NonNull String aliasId,
            @NonNull String displayText,
            @NonNull String normalizedText,
            @NonNull String aliasType,
            @NonNull String source
    ) {
        this.aliasId = aliasId;
        this.displayText = displayText;
        this.normalizedText = normalizedText;
        this.aliasType = aliasType;
        this.source = source;
    }
}
