package com.example.chatagent.capability.music.data.db;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.Index;
import androidx.room.PrimaryKey;
import com.example.chatagent.platform.database.HistoryRecordEntity;

@Entity(
        tableName = "media_playbacks",
        foreignKeys = {
                @ForeignKey(
                        entity = MediaTrackEntity.class,
                        parentColumns = "id",
                        childColumns = "trackId",
                        onDelete = ForeignKey.CASCADE
                ),
                @ForeignKey(
                        entity = HistoryRecordEntity.class,
                        parentColumns = "id",
                        childColumns = "historyId",
                        onDelete = ForeignKey.CASCADE
                )
        },
        indices = {@Index("trackId"), @Index("historyId"), @Index("startedAtEpochMs")}
)
public class MediaPlaybackEntity {
    @PrimaryKey
    @NonNull
    public final String id;
    @NonNull
    public final String trackId;
    @Nullable
    public final String historyId;
    @NonNull
    public final String contextType;
    public final int observedPlayCount;
    public final int playCount;
    public final long startedAtEpochMs;
    @Nullable
    public final Long endedAtEpochMs;
    @Nullable
    public final String endReason;
    @NonNull
    public final String sourcePackage;
    @NonNull
    public final String sourceApp;

    public MediaPlaybackEntity(
            @NonNull String id,
            @NonNull String trackId,
            @Nullable String historyId,
            @NonNull String contextType,
            int observedPlayCount,
            int playCount,
            long startedAtEpochMs,
            @Nullable Long endedAtEpochMs,
            @Nullable String endReason,
            @NonNull String sourcePackage,
            @NonNull String sourceApp
    ) {
        this.id = id;
        this.trackId = trackId;
        this.historyId = historyId;
        this.contextType = contextType;
        this.observedPlayCount = observedPlayCount;
        this.playCount = playCount;
        this.startedAtEpochMs = startedAtEpochMs;
        this.endedAtEpochMs = endedAtEpochMs;
        this.endReason = endReason;
        this.sourcePackage = sourcePackage;
        this.sourceApp = sourceApp;
    }
}
