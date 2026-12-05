package com.example.chatagent.feature.memory.data.db;

import com.example.chatagent.feature.chat.data.db.*;
import com.example.chatagent.platform.database.conversation.*;

import androidx.room.Embedded;
import androidx.room.Relation;
import java.util.List;

public class RouteUtteranceWithMemories {
    @Embedded public RouteUtteranceEntity utterance;
    @Relation(parentColumn = "sourceMessageId", entityColumn = "sourceMessageId")
    public List<RouteUtteranceTargetEntity> targets;
    /** All claims derived from this utterance, not necessarily all about its route. */
    @Relation(parentColumn = "sourceMessageId", entityColumn = "sourceMessageId")
    public List<AtomicClaimEntity> derivedClaims;
    @Relation(parentColumn = "sourceMessageId", entityColumn = "sourceMessageId", entity = ConversationStatementEntity.class)
    public List<ConversationStatementWithFields> statements;
}
