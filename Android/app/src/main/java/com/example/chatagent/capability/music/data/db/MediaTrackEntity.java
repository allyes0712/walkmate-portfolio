package com.example.chatagent.capability.music.data.db;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

@Entity(
        tableName = "music_tracks",
        indices = {
                @Index("canonicalKey"),
                @Index("externalTrackId"),
                @Index("lastStartedAtEpochMs")
        }
)
public class MediaTrackEntity {
    @PrimaryKey
    @NonNull
    public final String id;
    @NonNull
    public final String canonicalKey;
    @NonNull
    public final String sourcePackage;
    @NonNull
    public final String sourceApp;
    @NonNull
    public final String title;
    @NonNull
    public final String artist;
    @NonNull
    public final String album;
    @NonNull
    public final String artworkUrl;
    @Nullable
    public final Long externalTrackId;
    @Nullable
    public final Long collectionId;
    @Nullable
    public final Long durationMs;
    @NonNull
    public final String trackViewUrl;
    @NonNull
    public final String previewUrl;
    @NonNull
    public final String genre;
    @NonNull
    public final String releaseDate;
    public final long startedAtEpochMs;
    public final long lastStartedAtEpochMs;
    public final int playbackCount;
    @Nullable
    public final Long endedAtEpochMs;
    @Nullable
    public final String endReason;
    @Nullable
    public final String tempoStatus;
    @Nullable
    public final Float tempoBpm;
    @Nullable
    public final Float tempoConfidence;
    @Nullable
    public final Float tempoAnalyzedSeconds;
    @Nullable
    public final String tempoMessage;
    public final int bpmAcceptedCount;
    @Nullable
    public final Float bpmPendingOutlier;
    @Nullable
    public final String bpmPendingMeasurementId;
    @Nullable
    public final Float bpmPreviousAverage;
    @NonNull
    public final String bpmAggregateStatus;
    public final int analysisCount;

    public MediaTrackEntity(
            @NonNull String id,
            @NonNull String canonicalKey,
            @NonNull String sourcePackage,
            @NonNull String sourceApp,
            @NonNull String title,
            @NonNull String artist,
            @NonNull String album,
            @NonNull String artworkUrl,
            @Nullable Long externalTrackId,
            @Nullable Long collectionId,
            @Nullable Long durationMs,
            @NonNull String trackViewUrl,
            @NonNull String previewUrl,
            @NonNull String genre,
            @NonNull String releaseDate,
            long startedAtEpochMs,
            long lastStartedAtEpochMs,
            int playbackCount,
            @Nullable Long endedAtEpochMs,
            @Nullable String endReason,
            @Nullable String tempoStatus,
            @Nullable Float tempoBpm,
            @Nullable Float tempoConfidence,
            @Nullable Float tempoAnalyzedSeconds,
            @Nullable String tempoMessage,
            int bpmAcceptedCount,
            @Nullable Float bpmPendingOutlier,
            @Nullable String bpmPendingMeasurementId,
            @Nullable Float bpmPreviousAverage,
            @NonNull String bpmAggregateStatus,
            int analysisCount
    ) {
        this.id = id;
        this.canonicalKey = canonicalKey;
        this.sourcePackage = sourcePackage;
        this.sourceApp = sourceApp;
        this.title = title;
        this.artist = artist;
        this.album = album;
        this.artworkUrl = artworkUrl;
        this.externalTrackId = externalTrackId;
        this.collectionId = collectionId;
        this.durationMs = durationMs;
        this.trackViewUrl = trackViewUrl;
        this.previewUrl = previewUrl;
        this.genre = genre;
        this.releaseDate = releaseDate;
        this.startedAtEpochMs = startedAtEpochMs;
        this.lastStartedAtEpochMs = lastStartedAtEpochMs;
        this.playbackCount = playbackCount;
        this.endedAtEpochMs = endedAtEpochMs;
        this.endReason = endReason;
        this.tempoStatus = tempoStatus;
        this.tempoBpm = tempoBpm;
        this.tempoConfidence = tempoConfidence;
        this.tempoAnalyzedSeconds = tempoAnalyzedSeconds;
        this.tempoMessage = tempoMessage;
        this.bpmAcceptedCount = bpmAcceptedCount;
        this.bpmPendingOutlier = bpmPendingOutlier;
        this.bpmPendingMeasurementId = bpmPendingMeasurementId;
        this.bpmPreviousAverage = bpmPreviousAverage;
        this.bpmAggregateStatus = bpmAggregateStatus;
        this.analysisCount = analysisCount;
    }
}
