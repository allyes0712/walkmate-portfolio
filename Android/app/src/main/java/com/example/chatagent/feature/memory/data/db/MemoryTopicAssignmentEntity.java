package com.example.chatagent.feature.memory.data.db;

import com.example.chatagent.feature.chat.data.db.*;
import com.example.chatagent.platform.database.conversation.*;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.Index;

/** One L1 → L2 path from an atomic claim. Multiple rows may share the same topic node. */
@Entity(
        tableName = "memory_topic_assignments",
        primaryKeys = {"claimId", "l1Key", "l2Key"},
        foreignKeys = @ForeignKey(
                entity = AtomicClaimEntity.class,
                parentColumns = "id",
                childColumns = "claimId",
                onDelete = ForeignKey.CASCADE
        ),
        indices = {@Index("claimId"), @Index(value = {"l1Key", "l2Key"})}
)
public class MemoryTopicAssignmentEntity {
    @NonNull public final String claimId;
    @NonNull public final String l1Key;
    @NonNull public final String l1Label;
    @NonNull public final String l2Key;
    @NonNull public final String l2Label;
    public final long createdAt;

    public MemoryTopicAssignmentEntity(
            @NonNull String claimId,
            @NonNull String l1Key,
            @NonNull String l1Label,
            @NonNull String l2Key,
            @NonNull String l2Label,
            long createdAt
    ) {
        this.claimId = claimId;
        this.l1Key = l1Key;
        this.l1Label = l1Label;
        this.l2Key = l2Key;
        this.l2Label = l2Label;
        this.createdAt = createdAt;
    }
}
