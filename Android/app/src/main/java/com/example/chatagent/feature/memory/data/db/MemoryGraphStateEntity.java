package com.example.chatagent.feature.memory.data.db;

import com.example.chatagent.feature.chat.data.db.*;
import com.example.chatagent.platform.database.conversation.*;

import androidx.annotation.NonNull;
import androidx.room.Entity;

/** Records the exact input snapshot for a successfully cleaned L3 topic. */
@Entity(tableName = "memory_graph_states", primaryKeys = {"l1Key", "l2Key"})
public class MemoryGraphStateEntity {
    @NonNull public final String l1Key;
    @NonNull public final String l2Key;
    @NonNull public final String inputFingerprint;
    public final long cleanedAt;

    public MemoryGraphStateEntity(@NonNull String l1Key, @NonNull String l2Key,
                                  @NonNull String inputFingerprint, long cleanedAt) {
        this.l1Key = l1Key;
        this.l2Key = l2Key;
        this.inputFingerprint = inputFingerprint;
        this.cleanedAt = cleanedAt;
    }
}
