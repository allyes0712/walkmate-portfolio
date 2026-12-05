package com.example.chatagent.feature.chat.data.db;

import com.example.chatagent.feature.memory.data.db.*;
import com.example.chatagent.platform.database.conversation.*;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

@Entity(tableName = "conversations")
public class ConversationEntity {
    @PrimaryKey
    @NonNull
    public final String id;
    public final long startedAt;
    @Nullable
    public final Long endedAt;
    @Nullable
    public final String activeHistoryId;

    public ConversationEntity(@NonNull String id, long startedAt, @Nullable Long endedAt, @Nullable String activeHistoryId) {
        this.id = id;
        this.startedAt = startedAt;
        this.endedAt = endedAt;
        this.activeHistoryId = activeHistoryId;
    }
}
