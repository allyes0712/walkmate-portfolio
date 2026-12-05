package com.example.chatagent.feature.history.data.db;

import androidx.annotation.NonNull;

/** Address alias joined to the 50 m cell in which it was observed. */
public class LocationCellAliasName {
    @NonNull public final String cellId;
    @NonNull public final String displayText;
    @NonNull public final String aliasType;

    public LocationCellAliasName(@NonNull String cellId, @NonNull String displayText,
                                 @NonNull String aliasType) {
        this.cellId = cellId;
        this.displayText = displayText;
        this.aliasType = aliasType;
    }
}
