package com.example.chatagent.platform.database.conversation;

import com.example.chatagent.feature.chat.data.db.*;
import com.example.chatagent.feature.memory.data.db.*;

import android.content.Context;

import androidx.room.RoomDatabase;

/** Compatibility facade. Production memory tables live in the unified AppDatabase. */
public abstract class AiMemoryDatabase extends RoomDatabase {
    public abstract AiMemoryDao aiMemoryDao();

    public static com.example.chatagent.platform.database.AppDatabase getInstance(Context context) {
        return com.example.chatagent.platform.database.AppDatabase.getInstance(context);
    }
}
