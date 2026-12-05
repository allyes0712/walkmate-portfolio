package com.example.chatagent.feature.memory.data.db;

import com.example.chatagent.feature.chat.data.db.*;
import com.example.chatagent.platform.database.conversation.*;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.Index;

/** Direction is source -> target; symmetric relations use lexically ordered claim IDs. */
@Entity(tableName = "memory_claim_relations",
        primaryKeys = {"l1Key", "l2Key", "sourceClaimId", "targetClaimId", "relationType"},
        foreignKeys = {
                @ForeignKey(entity = AtomicClaimEntity.class, parentColumns = "id", childColumns = "sourceClaimId", onDelete = ForeignKey.CASCADE),
                @ForeignKey(entity = AtomicClaimEntity.class, parentColumns = "id", childColumns = "targetClaimId", onDelete = ForeignKey.CASCADE)
        },
        indices = {@Index("sourceClaimId"), @Index("targetClaimId"), @Index(value = {"l1Key", "l2Key"})})
public class MemoryClaimRelationEntity {
    @NonNull public final String l1Key;
    @NonNull public final String l2Key;
    @NonNull public final String sourceClaimId;
    @NonNull public final String targetClaimId;
    @NonNull public final String relationType;
    public final long createdAt;

    public MemoryClaimRelationEntity(@NonNull String l1Key, @NonNull String l2Key,
                                     @NonNull String sourceClaimId, @NonNull String targetClaimId,
                                     @NonNull String relationType, long createdAt) {
        this.l1Key = l1Key;
        this.l2Key = l2Key;
        this.sourceClaimId = sourceClaimId;
        this.targetClaimId = targetClaimId;
        this.relationType = relationType;
        this.createdAt = createdAt;
    }
}
