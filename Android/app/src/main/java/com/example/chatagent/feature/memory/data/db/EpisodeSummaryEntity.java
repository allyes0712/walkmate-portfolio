package com.example.chatagent.feature.memory.data.db;

import com.example.chatagent.feature.chat.data.db.*;
import com.example.chatagent.platform.database.conversation.*;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

@Entity(
        tableName = "episode_summaries",
        indices = {@Index(value = {"historyId"})}
)
public class EpisodeSummaryEntity {
    @PrimaryKey
    @NonNull
    public final String id;
    public final String historyId;
    public final String summary;
    public final String sourceClaimIds;
    public final long createdAt;
    public final long updatedAt;

    public EpisodeSummaryEntity(
            @NonNull String id,
            String historyId,
            String summary,
            String sourceClaimIds,
            long createdAt,
            long updatedAt
    ) {
        this.id = id;
        this.historyId = historyId;
        this.summary = summary;
        this.sourceClaimIds = sourceClaimIds;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }
}
