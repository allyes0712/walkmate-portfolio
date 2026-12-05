package com.example.chatagent.feature.history.data.db;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

@Entity(
        tableName = "history_search_records",
        indices = {
                @Index(value = {"timestamp"}),
                @Index(value = {"isWalkRecord", "timestamp"}),
                @Index(value = {"mediaPresent", "timestamp"}),
                @Index(value = {"weatherPresent", "timestamp"}),
                @Index(value = {"location", "timestamp"}),
                @Index(value = {"note", "timestamp"})
        }
)
public class HistorySearchEntity {
    @PrimaryKey
    @NonNull
    public final String id;
    public final long timestamp;
    public final boolean isWalkRecord;
    public final boolean mediaPresent;
    public final boolean weatherPresent;
    @NonNull
    public final String location;
    @NonNull
    public final String note;
    @NonNull
    public final String weatherText;

    public HistorySearchEntity(
            @NonNull String id,
            long timestamp,
            boolean isWalkRecord,
            boolean mediaPresent,
            boolean weatherPresent,
            String location,
            String note,
            String weatherText
    ) {
        this.id = id;
        this.timestamp = timestamp;
        this.isWalkRecord = isWalkRecord;
        this.mediaPresent = mediaPresent;
        this.weatherPresent = weatherPresent;
        this.location = location == null ? "" : location;
        this.note = note == null ? "" : note;
        this.weatherText = weatherText == null ? "" : weatherText;
    }
}
