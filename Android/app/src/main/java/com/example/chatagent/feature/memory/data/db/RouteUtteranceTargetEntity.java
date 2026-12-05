package com.example.chatagent.feature.memory.data.db;

import com.example.chatagent.feature.chat.data.db.*;
import com.example.chatagent.platform.database.conversation.*;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.Index;
import com.example.chatagent.platform.database.HistoryRecordEntity;

/** A confirmed target is a recorded route occurrence; candidate histories are never targets. */
@Entity(tableName = "route_utterance_targets", primaryKeys = {"sourceMessageId", "historyId"},
    foreignKeys = {
        @ForeignKey(entity = RouteUtteranceEntity.class, parentColumns = "sourceMessageId",
            childColumns = "sourceMessageId", onDelete = ForeignKey.CASCADE),
        @ForeignKey(entity = HistoryRecordEntity.class, parentColumns = "id",
            childColumns = "historyId", onDelete = ForeignKey.CASCADE)
    }, indices = {@Index("sourceMessageId"), @Index("historyId")})
public class RouteUtteranceTargetEntity {
    @NonNull public final String sourceMessageId;
    @NonNull public final String historyId;
    @NonNull public final String evidence;
    public final float confidence;

    public RouteUtteranceTargetEntity(@NonNull String sourceMessageId, @NonNull String historyId,
            @NonNull String evidence, float confidence) {
        this.sourceMessageId = sourceMessageId;
        this.historyId = historyId;
        this.evidence = evidence;
        this.confidence = confidence;
    }
}
