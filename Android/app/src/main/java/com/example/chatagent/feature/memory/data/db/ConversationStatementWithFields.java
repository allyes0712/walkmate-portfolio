package com.example.chatagent.feature.memory.data.db;

import com.example.chatagent.feature.chat.data.db.*;
import com.example.chatagent.platform.database.conversation.*;

import androidx.room.Embedded;
import androidx.room.Relation;
import java.util.List;

public class ConversationStatementWithFields {
    @Embedded public ConversationStatementEntity statement;
    @Relation(parentColumn = "id", entityColumn = "statementId")
    public List<ConversationStatementFieldEntity> fields;
    @Relation(parentColumn = "id", entityColumn = "statementId")
    public List<ConversationStatementHistoryLinkEntity> historyLinks;
}
