package com.example.chatagent.feature.chat.data.db;

import com.example.chatagent.feature.memory.data.db.*;
import com.example.chatagent.platform.database.conversation.*;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

@Entity(
        tableName = "chat_messages",
        indices = {@Index(value = {"conversationId", "createdAt"})}
)
public class ChatMessageEntity {
    @PrimaryKey
    @NonNull
    public final String id;
    public final String conversationId;
    public final String role;
    public final String text;
    public final long createdAt;
    public String photoUri;

    public ChatMessageEntity(@NonNull String id, String conversationId, String role, String text, long createdAt) {
        this.id = id;
        this.conversationId = conversationId;
        this.role = role;
        this.text = text;
        this.createdAt = createdAt;
    }
}
