package com.example.chatagent.feature.memory.data.db;

import com.example.chatagent.feature.chat.data.db.*;
import com.example.chatagent.platform.database.conversation.*;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/** Candidate timestamps for an atomic claim, ordered by AtomicMemoryTimePolicy. */
public class ClaimTimeRow {
    @NonNull public final String claimId;
    @Nullable public final Long historyAt;
    @Nullable public final Long messageAt;
    public final long generatedAt;

    public ClaimTimeRow(@NonNull String claimId, @Nullable Long historyAt,
            @Nullable Long messageAt, long generatedAt) {
        this.claimId = claimId;
        this.historyAt = historyAt;
        this.messageAt = messageAt;
        this.generatedAt = generatedAt;
    }
}
