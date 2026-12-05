package com.example.chatagent.feature.memory.data.db;

import com.example.chatagent.feature.chat.data.db.*;
import com.example.chatagent.platform.database.conversation.*;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

/** Original user evidence, retained independently of chat clearing and extraction. */
@Entity(tableName = "route_utterances")
public class RouteUtteranceEntity {
    @PrimaryKey @NonNull public final String sourceMessageId;
    @NonNull public final String text;
    public final long spokenAt;

    public RouteUtteranceEntity(@NonNull String sourceMessageId, @NonNull String text, long spokenAt) {
        this.sourceMessageId = sourceMessageId;
        this.text = text;
        this.spokenAt = spokenAt;
    }
}
