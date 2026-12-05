package com.example.chatagent.feature.memory.data.db;

import com.example.chatagent.feature.chat.data.db.*;
import com.example.chatagent.platform.database.conversation.*;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

@Entity(
        tableName = "pending_extractions",
        indices = {
                @Index(value = {"sourceMessageId"}, unique = true),
                @Index(value = {"status", "createdAt"}),
                @Index(value = {"conversationId"}),
                @Index(value = {"historyId"})
        }
)
public class PendingExtractionEntity {
    @PrimaryKey
    @NonNull
    public final String id;
    public final String conversationId;
    public final String sourceMessageId;
    @Nullable
    public final String historyId;
    public final String triggerReason;
    public final String status;
    public final int attemptCount;
    public final long createdAt;
    public final long updatedAt;
    @Nullable
    public final String lastError;

    public PendingExtractionEntity(
            @NonNull String id,
            String conversationId,
            String sourceMessageId,
            @Nullable String historyId,
            String triggerReason,
            String status,
            int attemptCount,
            long createdAt,
            long updatedAt,
            @Nullable String lastError
    ) {
        this.id = id;
        this.conversationId = conversationId;
        this.sourceMessageId = sourceMessageId;
        this.historyId = historyId;
        this.triggerReason = triggerReason;
        this.status = status;
        this.attemptCount = attemptCount;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
        this.lastError = lastError;
    }
}
