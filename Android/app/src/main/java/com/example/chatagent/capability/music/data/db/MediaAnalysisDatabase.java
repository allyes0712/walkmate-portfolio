package com.example.chatagent.capability.music.data.db;

import android.content.Context;
import com.example.chatagent.platform.database.AppDatabase;

/** Legacy entry point; the only physical database is AppDatabase/app.db. */
public final class MediaAnalysisDatabase {
    private MediaAnalysisDatabase() {}

    public static AppDatabase getInstance(Context context) {
        return AppDatabase.getInstance(context);
    }
}
