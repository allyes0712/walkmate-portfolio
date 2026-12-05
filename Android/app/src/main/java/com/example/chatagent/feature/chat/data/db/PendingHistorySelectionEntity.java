package com.example.chatagent.feature.chat.data.db;

import com.example.chatagent.feature.memory.data.db.*;
import com.example.chatagent.platform.database.conversation.*;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

@Entity(tableName = "pending_history_selections")
public class PendingHistorySelectionEntity {
    @PrimaryKey
    @NonNull
    public final String conversationId;
    @NonNull
    public final String sourceMessageId;
    @NonNull
    public final String assistantMessageId;
    @NonNull
    public final String userText;
    @NonNull
    public final String candidateHistoryIds;
    public final long createdAt;

    public PendingHistorySelectionEntity(
            @NonNull String conversationId,
            String sourceMessageId,
            String assistantMessageId,
            String userText,
            String candidateHistoryIds,
            long createdAt
    ) {
        this.conversationId = conversationId;
        this.sourceMessageId = sourceMessageId;
        this.assistantMessageId = assistantMessageId;
        this.userText = userText;
        this.candidateHistoryIds = candidateHistoryIds;
        this.createdAt = createdAt;
    }
}
