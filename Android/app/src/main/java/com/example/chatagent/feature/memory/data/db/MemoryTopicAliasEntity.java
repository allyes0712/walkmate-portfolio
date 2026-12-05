package com.example.chatagent.feature.memory.data.db;

import com.example.chatagent.feature.chat.data.db.*;
import com.example.chatagent.platform.database.conversation.*;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.Index;

/** A former L2 name resolves to the current canonical L2 within one L1. */
@Entity(tableName = "memory_topic_aliases", primaryKeys = {"l1Key", "aliasKey"},
        indices = {@Index(value = {"l1Key", "canonicalKey"})})
public class MemoryTopicAliasEntity {
    @NonNull public final String l1Key;
    @NonNull public final String aliasKey;
    @NonNull public final String canonicalKey;
    @NonNull public final String canonicalLabel;
    public final long updatedAt;

    public MemoryTopicAliasEntity(@NonNull String l1Key, @NonNull String aliasKey,
                                  @NonNull String canonicalKey, @NonNull String canonicalLabel,
                                  long updatedAt) {
        this.l1Key = l1Key;
        this.aliasKey = aliasKey;
        this.canonicalKey = canonicalKey;
        this.canonicalLabel = canonicalLabel;
        this.updatedAt = updatedAt;
    }
}
