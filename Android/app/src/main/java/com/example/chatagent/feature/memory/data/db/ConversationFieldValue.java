package com.example.chatagent.feature.memory.data.db;

import com.example.chatagent.feature.chat.data.db.*;
import com.example.chatagent.platform.database.conversation.*;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/** User-stated evidence; never a sensor History observation. */
public class ConversationFieldValue {
    @NonNull public final String sourceMessageId;
    public final long sourceMessageCreatedAt;
    @Nullable public final String historyId;
    @Nullable public final String entityKey;
    @Nullable public final String entityLabel;
    @NonNull public final String expression;
    @NonNull public final String fieldValue;
    @NonNull public final String sourceEvidence;
    @NonNull public final String topic;
    @Nullable public final String sentiment;
    public final long createdAt;

    public ConversationFieldValue(@NonNull String sourceMessageId, long sourceMessageCreatedAt,
            @Nullable String historyId, @Nullable String entityKey, @Nullable String entityLabel,
            @NonNull String expression, @NonNull String fieldValue, @NonNull String sourceEvidence, @NonNull String topic,
            @Nullable String sentiment, long createdAt) {
        this.sourceMessageId = sourceMessageId;
        this.sourceMessageCreatedAt = sourceMessageCreatedAt;
        this.historyId = historyId;
        this.entityKey = entityKey;
        this.entityLabel = entityLabel;
        this.expression = expression;
        this.fieldValue = fieldValue;
        this.sourceEvidence = sourceEvidence;
        this.topic = topic;
        this.sentiment = sentiment;
        this.createdAt = createdAt;
    }
}
