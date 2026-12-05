package com.example.chatagent.feature.chat.data.db;

import com.example.chatagent.feature.memory.data.db.*;
import com.example.chatagent.platform.database.conversation.*;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

@Entity(
        tableName = "message_context_links",
        indices = {
                @Index(value = {"messageId"}),
                @Index(value = {"historyId"})
        }
)
public class MessageContextLinkEntity {
    @PrimaryKey
    @NonNull
    public final String id;
    public final String messageId;
    @Nullable
    public final String historyId;
    public final String linkType;
    public final float confidence;
    public final long createdAt;

    public MessageContextLinkEntity(
            @NonNull String id,
            String messageId,
            @Nullable String historyId,
            String linkType,
            float confidence,
            long createdAt
    ) {
        this.id = id;
        this.messageId = messageId;
        this.historyId = historyId;
        this.linkType = linkType;
        this.confidence = confidence;
        this.createdAt = createdAt;
    }
}
