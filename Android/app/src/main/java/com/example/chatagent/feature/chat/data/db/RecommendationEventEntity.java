package com.example.chatagent.feature.chat.data.db;

import com.example.chatagent.feature.memory.data.db.*;
import com.example.chatagent.platform.database.conversation.*;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.PrimaryKey;

/** Recommendation snapshot or feedback, owned by its chat message. */
@Entity(tableName = "recommendation_events", foreignKeys = @ForeignKey(
    entity = ChatMessageEntity.class, parentColumns = "id", childColumns = "messageId",
    onDelete = ForeignKey.CASCADE))
public class RecommendationEventEntity {
    @PrimaryKey @NonNull public final String messageId;
    @NonNull public final String payload;
    public RecommendationEventEntity(@NonNull String messageId, @NonNull String payload) {
        this.messageId = messageId;
        this.payload = payload;
    }
}
