package com.example.chatagent.platform.database;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.Index;
@Entity(tableName="history_playlist_entries", primaryKeys={"historyId","position"}, foreignKeys=@ForeignKey(entity=HistoryRecordEntity.class,parentColumns="id",childColumns="historyId",onDelete=ForeignKey.CASCADE), indices={@Index("historyId")})
public class HistoryPlaylistEntity {
    @NonNull public final String historyId;
     public final int position;
    @NonNull public final String title;
    @NonNull public final String artist;
    @NonNull public final String album;
    @NonNull public final String appName;
    @NonNull public final String sourcePackage;
     public final boolean isPlaying;
     public final boolean hasMedia;
    @NonNull public final String artworkUrl;
    @Nullable public final Long externalTrackId;
    @Nullable public final Long collectionId;
    @NonNull public final String trackViewUrl;
    @NonNull public final String previewUrl;
    @NonNull public final String genre;
    @NonNull public final String releaseDate;
    @NonNull public final String metadataSource;
     public final int playCount;
    @Nullable public final Long durationMs;
    @Nullable public String walkPlayPositions;
    public HistoryPlaylistEntity(@NonNull String historyId, int position, @NonNull String title, @NonNull String artist, @NonNull String album, @NonNull String appName, @NonNull String sourcePackage, boolean isPlaying, boolean hasMedia, @NonNull String artworkUrl, @Nullable Long externalTrackId, @Nullable Long collectionId, @NonNull String trackViewUrl, @NonNull String previewUrl, @NonNull String genre, @NonNull String releaseDate, @NonNull String metadataSource, int playCount, @Nullable Long durationMs) {
        this.historyId = historyId;
        this.position = position;
        this.title = title;
        this.artist = artist;
        this.album = album;
        this.appName = appName;
        this.sourcePackage = sourcePackage;
        this.isPlaying = isPlaying;
        this.hasMedia = hasMedia;
        this.artworkUrl = artworkUrl;
        this.externalTrackId = externalTrackId;
        this.collectionId = collectionId;
        this.trackViewUrl = trackViewUrl;
        this.previewUrl = previewUrl;
        this.genre = genre;
        this.releaseDate = releaseDate;
        this.metadataSource = metadataSource;
        this.playCount = playCount;
        this.durationMs = durationMs;
    }
}
