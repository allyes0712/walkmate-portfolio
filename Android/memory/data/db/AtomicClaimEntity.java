package com.example.chatagent.feature.memory.data.db;

import com.example.chatagent.feature.chat.data.db.*;
import com.example.chatagent.platform.database.conversation.*;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.room.Entity;
import androidx.room.ColumnInfo;
import androidx.room.Index;
import androidx.room.PrimaryKey;

@Entity(
        tableName = "atomic_claims",
        indices = {
                @Index(value = {"sourceMessageId"}),
                @Index(value = {"historyId"}),
                @Index(value = {"mediaId"}),
                @Index(value = {"topic"})
        }
)
public class AtomicClaimEntity {
    @PrimaryKey
    @NonNull
    public final String id;
    public final String sourceMessageId;
    @Nullable
    public final String historyId;
    @Nullable
    public final String mediaId;
    @NonNull
    public final String expression;
    @NonNull
    public final String reason;
    @NonNull
    public final String topic;
    /** JSON array containing only the supported History field names. */
    @NonNull
    public final String historyFields;
    @Nullable
    public final String sentiment;
    @NonNull
    @ColumnInfo(name = "profile_type", defaultValue = "none")
    public final String profileType;
    public final long createdAt;

    public AtomicClaimEntity(
            @NonNull String id,
            String sourceMessageId,
            @Nullable String historyId,
            @Nullable String mediaId,
            @NonNull String expression,
            @NonNull String reason,
            @NonNull String topic,
            @NonNull String historyFields,
            @Nullable String sentiment,
            @NonNull String profileType,
            long createdAt
    ) {
        this.id = id;
        this.sourceMessageId = sourceMessageId;
        this.historyId = historyId;
        this.mediaId = mediaId;
        this.expression = expression;
        this.reason = reason;
        this.topic = topic;
        this.historyFields = historyFields;
        this.sentiment = sentiment;
        this.profileType = profileType;
        this.createdAt = createdAt;
    }
}
