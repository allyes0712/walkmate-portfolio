package com.example.chatagent.feature.chat.data.db;

import com.example.chatagent.feature.memory.data.db.*;
import com.example.chatagent.platform.database.conversation.*;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.Index;

@Entity(tableName = "message_entity_links", primaryKeys = {"messageId", "entityType", "entityKey"},
        foreignKeys = @ForeignKey(entity = ChatMessageEntity.class, parentColumns = "id", childColumns = "messageId", onDelete = ForeignKey.CASCADE),
        indices = {@Index("messageId"), @Index(value = {"entityType", "entityKey"})})
public class MessageEntityLinkEntity {
    @NonNull public final String messageId;
    @NonNull public final String entityType;
    @NonNull public final String entityKey;
    @NonNull public final String label;
    @Nullable public final String historyId;
    @NonNull public final String evidence;
    public final float confidence;

    public MessageEntityLinkEntity(@NonNull String messageId, @NonNull String entityType,
            @NonNull String entityKey, @NonNull String label, @Nullable String historyId,
            @NonNull String evidence, float confidence) {
        this.messageId = messageId; this.entityType = entityType; this.entityKey = entityKey;
        this.label = label; this.historyId = historyId; this.evidence = evidence; this.confidence = confidence;
    }
}
