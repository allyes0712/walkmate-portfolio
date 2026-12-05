package com.example.chatagent.feature.history.data.db;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

@Entity(tableName = "history_embeddings")
public class HistoryEmbeddingEntity {
    @PrimaryKey
    @NonNull
    public final String historyId;
    @NonNull
    public final byte[] wholeEmbedding;
    public final byte[] locationEmbedding;
    public final byte[] noteEmbedding;
    public final byte[] weatherEmbedding;
    public final byte[] mediaEmbedding;

    public HistoryEmbeddingEntity(
            @NonNull String historyId,
            @NonNull byte[] wholeEmbedding,
            byte[] locationEmbedding,
            byte[] noteEmbedding,
            byte[] weatherEmbedding,
            byte[] mediaEmbedding
    ) {
        this.historyId = historyId;
        this.wholeEmbedding = wholeEmbedding;
        this.locationEmbedding = locationEmbedding;
        this.noteEmbedding = noteEmbedding;
        this.weatherEmbedding = weatherEmbedding;
        this.mediaEmbedding = mediaEmbedding;
    }
}
