package com.example.chatagent.feature.memory.data.db;

import com.example.chatagent.feature.chat.data.db.*;
import com.example.chatagent.platform.database.conversation.*;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.Index;

/** Field records the provenance of a link, not a mutually exclusive statement category.
 * History IDs remain soft references so imported evidence with missing History is preserved. */
@Entity(tableName = "conversation_statement_history_links", primaryKeys = {"statementId", "field", "historyId"},
    foreignKeys = @ForeignKey(entity = ConversationStatementFieldEntity.class,
        parentColumns = {"statementId", "field"}, childColumns = {"statementId", "field"}, onDelete = ForeignKey.CASCADE),
    indices = {@Index(value = {"statementId", "field"}), @Index("historyId")})
public class ConversationStatementHistoryLinkEntity {
    @NonNull public final String statementId;
    @NonNull public final String field;
    @NonNull public final String historyId;

    public ConversationStatementHistoryLinkEntity(@NonNull String statementId, @NonNull String field,
            @NonNull String historyId) {
        this.statementId = statementId; this.field = field; this.historyId = historyId;
    }
}
