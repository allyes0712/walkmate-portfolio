package com.example.chatagent.feature.memory.data.db;

import com.example.chatagent.feature.chat.data.db.*;
import com.example.chatagent.platform.database.conversation.*;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

/** Cleaned fact derived from atomic memories. L2 columns are retained for legacy storage compatibility. */
@Entity(tableName = "profile_entries", indices = {
        @Index(value = {"l1Key", "l2Key"}),
        @Index(value = {"type", "status"})
})
public class ProfileEntryEntity {
    @PrimaryKey @NonNull public final String id;
    @NonNull public final String l1Key;
    @NonNull public final String l1Label;
    @NonNull public final String l2Key;
    @NonNull public final String l2Label;
    @NonNull public final String type;
    @NonNull public final String subject;
    @NonNull public final String statement;
    @NonNull public final String status;
    @NonNull public final String sourceClaimIds;
    /** Latest effective source time. Legacy column name retained for database compatibility. */
    @Nullable public final Long latestSourceMessageAt;
    public final long cleanedAt;

    public ProfileEntryEntity(@NonNull String id, @NonNull String l1Key, @NonNull String l1Label,
            @NonNull String l2Key, @NonNull String l2Label, @NonNull String type,
            @NonNull String subject, @NonNull String statement, @NonNull String status,
            @NonNull String sourceClaimIds, @Nullable Long latestSourceMessageAt, long cleanedAt) {
        this.id = id;
        this.l1Key = l1Key;
        this.l1Label = l1Label;
        this.l2Key = l2Key;
        this.l2Label = l2Label;
        this.type = type;
        this.subject = subject;
        this.statement = statement;
        this.status = status;
        this.sourceClaimIds = sourceClaimIds;
        this.latestSourceMessageAt = latestSourceMessageAt;
        this.cleanedAt = cleanedAt;
    }
}
