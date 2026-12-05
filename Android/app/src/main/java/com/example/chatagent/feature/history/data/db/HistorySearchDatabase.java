package com.example.chatagent.feature.history.data.db;

import android.content.Context;

import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;

@Database(
        entities = {
                HistorySearchEntity.class,
                WeatherSnapshotEntity.class
                ,HistoryEmbeddingEntity.class
        },
        version = 6,
        exportSchema = true
)
public abstract class HistorySearchDatabase extends RoomDatabase {
    public abstract HistorySearchDao historySearchDao();

    /** Compatibility entry point: production always uses the unified database. */
    public static com.example.chatagent.platform.database.AppDatabase getInstance(Context context) {
        return com.example.chatagent.platform.database.AppDatabase.getInstance(context);
    }

    private static final androidx.room.migration.Migration MIGRATION_1_2 =
            new androidx.room.migration.Migration(1, 2) {
                @Override
                public void migrate(androidx.sqlite.db.SupportSQLiteDatabase db) {
                    db.execSQL("CREATE TABLE IF NOT EXISTS `media_items` (" +
                            "`id` TEXT NOT NULL, `canonicalKey` TEXT NOT NULL, `title` TEXT NOT NULL, " +
                            "`artist` TEXT NOT NULL, `album` TEXT NOT NULL, PRIMARY KEY(`id`))");
                    db.execSQL("CREATE TABLE IF NOT EXISTS `history_media` (" +
                            "`historyId` TEXT NOT NULL, `mediaId` TEXT NOT NULL, `playedAt` INTEGER NOT NULL, " +
                            "`source` TEXT NOT NULL, PRIMARY KEY(`historyId`, `mediaId`))");
                    db.execSQL("CREATE TABLE IF NOT EXISTS `weather_snapshots` (" +
                            "`id` TEXT NOT NULL, `condition` TEXT NOT NULL, `temperature` REAL, " +
                            "`humidity` REAL, `capturedAt` INTEGER NOT NULL, PRIMARY KEY(`id`))");
                }
            };

    private static final androidx.room.migration.Migration MIGRATION_2_3 =
            new androidx.room.migration.Migration(2, 3) {
                @Override
                public void migrate(androidx.sqlite.db.SupportSQLiteDatabase db) {
                    db.execSQL("ALTER TABLE `history_search_records` ADD COLUMN `location` TEXT NOT NULL DEFAULT ''");
                    db.execSQL("ALTER TABLE `history_search_records` ADD COLUMN `note` TEXT NOT NULL DEFAULT ''");
                    db.execSQL("ALTER TABLE `history_search_records` ADD COLUMN `weatherText` TEXT NOT NULL DEFAULT ''");
                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_history_search_records_location_timestamp` ON `history_search_records` (`location`, `timestamp`)");
                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_history_search_records_note_timestamp` ON `history_search_records` (`note`, `timestamp`)");
                }
            };

    private static final androidx.room.migration.Migration MIGRATION_3_4 =
            new androidx.room.migration.Migration(3, 4) {
                @Override
                public void migrate(androidx.sqlite.db.SupportSQLiteDatabase db) {
                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_history_search_records_location_timestamp` ON `history_search_records` (`location`, `timestamp`)");
                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_history_search_records_note_timestamp` ON `history_search_records` (`note`, `timestamp`)");
                }
            };

    private static final androidx.room.migration.Migration MIGRATION_4_5 =
            new androidx.room.migration.Migration(4, 5) {
                @Override
                public void migrate(androidx.sqlite.db.SupportSQLiteDatabase db) {
                    db.execSQL("CREATE TABLE IF NOT EXISTS `history_embeddings` (" +
                            "`historyId` TEXT NOT NULL, `wholeEmbedding` BLOB NOT NULL, " +
                            "`locationEmbedding` BLOB, `noteEmbedding` BLOB, " +
                            "`weatherEmbedding` BLOB, `mediaEmbedding` BLOB, " +
                            "PRIMARY KEY(`historyId`))");
                }
            };

    private static final androidx.room.migration.Migration MIGRATION_5_6 =
            new androidx.room.migration.Migration(5, 6) {
                @Override
                public void migrate(androidx.sqlite.db.SupportSQLiteDatabase db) {
                    db.execSQL("DROP TABLE IF EXISTS `history_media`");
                    db.execSQL("DROP TABLE IF EXISTS `media_items`");
                }
            };
}
