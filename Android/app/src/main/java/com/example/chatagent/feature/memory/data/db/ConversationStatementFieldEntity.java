package com.example.chatagent.feature.memory.data.db;

import com.example.chatagent.feature.chat.data.db.*;
import com.example.chatagent.platform.database.conversation.*;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.Index;

@Entity(tableName = "conversation_statement_fields", primaryKeys = {"statementId", "field"},
    foreignKeys = @ForeignKey(entity = ConversationStatementEntity.class, parentColumns = "id",
        childColumns = "statementId", onDelete = ForeignKey.CASCADE),
    indices = {@Index("statementId"), @Index(value = {"field", "entityKey"})})
public class ConversationStatementFieldEntity {
    @NonNull public final String statementId;
    @NonNull public final String field;
    @NonNull public final String fieldValue;
    @Nullable public final String entityKey;
    @Nullable public final String entityLabel;

    public ConversationStatementFieldEntity(@NonNull String statementId, @NonNull String field,
            @NonNull String fieldValue, @Nullable String entityKey, @Nullable String entityLabel) {
        this.statementId = statementId; this.field = field; this.fieldValue = fieldValue;
        this.entityKey = entityKey; this.entityLabel = entityLabel;
    }
}
