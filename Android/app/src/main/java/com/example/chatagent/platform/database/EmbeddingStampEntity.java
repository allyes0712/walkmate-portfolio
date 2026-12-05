package com.example.chatagent.platform.database;
import androidx.room.*;
import androidx.annotation.NonNull;
@Entity(tableName="history_embedding_stamps")
public class EmbeddingStampEntity {
    @PrimaryKey @NonNull public final String historyId;
    @NonNull public final String modelKey;
    @NonNull public final String sourceHash;
    public EmbeddingStampEntity(@NonNull String historyId,@NonNull String modelKey,@NonNull String sourceHash) {
        this.historyId=historyId; this.modelKey=modelKey; this.sourceHash=sourceHash;
    }
}
