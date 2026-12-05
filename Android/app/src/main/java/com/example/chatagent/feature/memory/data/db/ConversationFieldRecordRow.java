package com.example.chatagent.feature.memory.data.db;

import com.example.chatagent.feature.chat.data.db.*;
import com.example.chatagent.platform.database.conversation.*;

import androidx.room.DatabaseView;
import androidx.room.Embedded;

/** Read-only field projection for existing weather/media consumers; facts are stored once. */
@DatabaseView(viewName = "conversation_field_records", value = ConversationFieldRecordRow.SELECT)
public class ConversationFieldRecordRow {
    public static final String SELECT = "SELECT s.id, f.field, s.sourceMessageId, s.sourceMessageCreatedAt, " +
        "h.historyId, f.entityKey, f.entityLabel, s.expression, f.fieldValue, s.sourceEvidence, " +
        "s.topic, s.sentiment, s.createdAt FROM conversation_statements s " +
        "JOIN conversation_statement_fields f ON f.statementId = s.id " +
        "LEFT JOIN conversation_statement_history_links h ON h.statementId = f.statementId AND h.field = f.field";
    public String id;
    public String field;
    @Embedded public ConversationFieldValue value;
}
