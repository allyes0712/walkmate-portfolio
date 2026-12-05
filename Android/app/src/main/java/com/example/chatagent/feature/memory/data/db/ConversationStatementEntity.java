package com.example.chatagent.feature.memory.data.db;

import com.example.chatagent.feature.chat.data.db.*;
import com.example.chatagent.platform.database.conversation.*;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

/** One extracted fact. Field tags and History targets are stored separately. */
@Entity(tableName = "conversation_statements", indices = {@Index("sourceMessageId"), @Index("createdAt")})
public class ConversationStatementEntity {
    @PrimaryKey @NonNull public final String id;
    @NonNull public final String sourceMessageId;
    public final long sourceMessageCreatedAt;
    @NonNull public final String expression;
    @NonNull public final String sourceEvidence;
    @NonNull public final String topic;
    @Nullable public final String sentiment;
    public final long createdAt;

    public ConversationStatementEntity(@NonNull String id, @NonNull String sourceMessageId,
            long sourceMessageCreatedAt, @NonNull String expression, @NonNull String sourceEvidence,
            @NonNull String topic, @Nullable String sentiment, long createdAt) {
        this.id = id; this.sourceMessageId = sourceMessageId; this.sourceMessageCreatedAt = sourceMessageCreatedAt;
        this.expression = expression; this.sourceEvidence = sourceEvidence; this.topic = topic;
        this.sentiment = sentiment; this.createdAt = createdAt;
    }
}
