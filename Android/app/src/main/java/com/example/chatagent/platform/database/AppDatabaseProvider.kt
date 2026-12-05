package com.example.chatagent.platform.database

import android.content.Context
import androidx.room.Room
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.chatagent.platform.database.migration.LegacyDatabaseImporter

object AppDatabaseProvider {
    internal val migration1To2 = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE history_records ADD COLUMN colorFindTargetHex TEXT")
            db.execSQL("ALTER TABLE history_records ADD COLUMN colorFindMatched INTEGER")
        }
    }
    internal val migration2To3 = object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.query("SELECT id FROM media_playbacks WHERE historyId IS NOT NULL AND historyId NOT IN (SELECT id FROM history_records) LIMIT 1")
                .use { check(!it.moveToFirst()) { "원본 History가 없는 음악 연결이 있습니다. 기존 DB를 보존하고 이전을 중단합니다." } }
            db.execSQL("""
                CREATE TABLE IF NOT EXISTS media_playbacks_new (
                    id TEXT NOT NULL PRIMARY KEY,
                    trackId TEXT NOT NULL,
                    historyId TEXT,
                    contextType TEXT NOT NULL,
                    observedPlayCount INTEGER NOT NULL,
                    playCount INTEGER NOT NULL,
                    startedAtEpochMs INTEGER NOT NULL,
                    endedAtEpochMs INTEGER,
                    endReason TEXT,
                    sourcePackage TEXT NOT NULL,
                    sourceApp TEXT NOT NULL,
                    FOREIGN KEY(trackId) REFERENCES music_tracks(id) ON UPDATE NO ACTION ON DELETE CASCADE,
                    FOREIGN KEY(historyId) REFERENCES history_records(id) ON UPDATE NO ACTION ON DELETE CASCADE
                )
            """.trimIndent())
            db.execSQL("""
                INSERT INTO media_playbacks_new
                    (id, trackId, historyId, contextType, observedPlayCount, playCount,
                     startedAtEpochMs, endedAtEpochMs, endReason, sourcePackage, sourceApp)
                SELECT id, trackId, historyId, contextType, observedPlayCount, playCount,
                       startedAtEpochMs, endedAtEpochMs, endReason, sourcePackage, sourceApp
                FROM media_playbacks
            """.trimIndent())
            db.execSQL("DROP TABLE media_playbacks")
            db.execSQL("ALTER TABLE media_playbacks_new RENAME TO media_playbacks")
            db.execSQL("CREATE INDEX IF NOT EXISTS index_media_playbacks_trackId ON media_playbacks(trackId)")
            db.execSQL("CREATE INDEX IF NOT EXISTS index_media_playbacks_historyId ON media_playbacks(historyId)")
            db.execSQL("CREATE INDEX IF NOT EXISTS index_media_playbacks_startedAtEpochMs ON media_playbacks(startedAtEpochMs)")
            db.query("PRAGMA foreign_key_check").use {
                check(!it.moveToFirst()) { "음악 외래키 검증에 실패했습니다. 기존 DB를 보존하고 이전을 중단합니다." }
            }
        }
    }
    internal val migration3To4 = object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("""
                CREATE TABLE IF NOT EXISTS atomic_claims_new (
                    id TEXT NOT NULL PRIMARY KEY,
                    sourceMessageId TEXT,
                    historyId TEXT,
                    topicId TEXT,
                    mediaId TEXT,
                    expression TEXT NOT NULL,
                    reason TEXT NOT NULL,
                    topic TEXT NOT NULL,
                    historyFields TEXT NOT NULL,
                    sentiment TEXT,
                    createdAt INTEGER NOT NULL
                )
            """.trimIndent())
            db.execSQL("""
                INSERT INTO atomic_claims_new
                    (id, sourceMessageId, historyId, topicId, mediaId, expression,
                     reason, topic, historyFields, sentiment, createdAt)
                SELECT id, sourceMessageId, historyId, topicId, mediaId, COALESCE(value, ''),
                       '기존 스키마에서 이전됨', COALESCE(type, 'legacy'),
                       CASE type
                           WHEN 'MEDIA_FEEDBACK' THEN '["MEDIA"]'
                           WHEN 'WEATHER_FEEDBACK' THEN '["WEATHER"]'
                           WHEN 'ROUTE_FEEDBACK' THEN '["ROUTE"]'
                           ELSE '[]'
                       END,
                       sentiment, createdAt
                FROM atomic_claims
            """.trimIndent())
            db.execSQL("DROP TABLE atomic_claims")
            db.execSQL("ALTER TABLE atomic_claims_new RENAME TO atomic_claims")
            db.execSQL("CREATE INDEX IF NOT EXISTS index_atomic_claims_sourceMessageId ON atomic_claims(sourceMessageId)")
            db.execSQL("CREATE INDEX IF NOT EXISTS index_atomic_claims_historyId ON atomic_claims(historyId)")
            db.execSQL("CREATE INDEX IF NOT EXISTS index_atomic_claims_topicId ON atomic_claims(topicId)")
            db.execSQL("CREATE INDEX IF NOT EXISTS index_atomic_claims_mediaId ON atomic_claims(mediaId)")
            db.execSQL("CREATE INDEX IF NOT EXISTS index_atomic_claims_topic ON atomic_claims(topic)")
        }
    }
    internal val migration4To5 = object : Migration(4, 5) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("""
                CREATE TABLE atomic_claims_new (
                    id TEXT NOT NULL PRIMARY KEY,
                    sourceMessageId TEXT,
                    historyId TEXT,
                    mediaId TEXT,
                    expression TEXT NOT NULL,
                    reason TEXT NOT NULL,
                    topic TEXT NOT NULL,
                    historyFields TEXT NOT NULL,
                    sentiment TEXT,
                    createdAt INTEGER NOT NULL
                )
            """.trimIndent())
            db.execSQL("""
                INSERT INTO atomic_claims_new
                    (id, sourceMessageId, historyId, mediaId, expression, reason,
                     topic, historyFields, sentiment, createdAt)
                SELECT id, sourceMessageId, historyId, mediaId, expression, reason,
                       topic, historyFields, sentiment, createdAt
                FROM atomic_claims
            """.trimIndent())
            db.execSQL("DROP TABLE atomic_claims")
            db.execSQL("ALTER TABLE atomic_claims_new RENAME TO atomic_claims")
            db.execSQL("CREATE INDEX index_atomic_claims_sourceMessageId ON atomic_claims(sourceMessageId)")
            db.execSQL("CREATE INDEX index_atomic_claims_historyId ON atomic_claims(historyId)")
            db.execSQL("CREATE INDEX index_atomic_claims_mediaId ON atomic_claims(mediaId)")
            db.execSQL("CREATE INDEX index_atomic_claims_topic ON atomic_claims(topic)")

            db.execSQL("""
                CREATE TABLE pending_extractions_new (
                    id TEXT NOT NULL PRIMARY KEY,
                    conversationId TEXT,
                    sourceMessageId TEXT,
                    historyId TEXT,
                    triggerReason TEXT,
                    status TEXT,
                    attemptCount INTEGER NOT NULL,
                    createdAt INTEGER NOT NULL,
                    updatedAt INTEGER NOT NULL,
                    lastError TEXT
                )
            """.trimIndent())
            db.execSQL("""
                INSERT INTO pending_extractions_new
                    (id, conversationId, sourceMessageId, historyId, triggerReason,
                     status, attemptCount, createdAt, updatedAt, lastError)
                SELECT id, conversationId, sourceMessageId, historyId, triggerReason,
                       status, attemptCount, createdAt, updatedAt, lastError
                FROM pending_extractions
            """.trimIndent())
            db.execSQL("DROP TABLE pending_extractions")
            db.execSQL("ALTER TABLE pending_extractions_new RENAME TO pending_extractions")
            db.execSQL("CREATE UNIQUE INDEX index_pending_extractions_sourceMessageId ON pending_extractions(sourceMessageId)")
            db.execSQL("CREATE INDEX index_pending_extractions_status_createdAt ON pending_extractions(status, createdAt)")
            db.execSQL("CREATE INDEX index_pending_extractions_conversationId ON pending_extractions(conversationId)")
            db.execSQL("CREATE INDEX index_pending_extractions_historyId ON pending_extractions(historyId)")

            db.execSQL("""
                CREATE TABLE pending_history_selections_new (
                    conversationId TEXT NOT NULL PRIMARY KEY,
                    sourceMessageId TEXT NOT NULL,
                    assistantMessageId TEXT NOT NULL,
                    userText TEXT NOT NULL,
                    candidateHistoryIds TEXT NOT NULL,
                    createdAt INTEGER NOT NULL
                )
            """.trimIndent())
            db.execSQL("""
                INSERT INTO pending_history_selections_new
                    (conversationId, sourceMessageId, assistantMessageId, userText,
                     candidateHistoryIds, createdAt)
                SELECT conversationId, sourceMessageId, assistantMessageId, userText,
                       candidateHistoryIds, createdAt
                FROM pending_history_selections
            """.trimIndent())
            db.execSQL("DROP TABLE pending_history_selections")
            db.execSQL("ALTER TABLE pending_history_selections_new RENAME TO pending_history_selections")
        }
    }
    internal val migration5To6 = object : Migration(5, 6) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE history_records ADD COLUMN walkStepCount INTEGER")
        }
    }
    internal val migration6To7 = object : Migration(6, 7) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE history_route_points ADD COLUMN recordedAtEpochMs INTEGER")
            db.execSQL("ALTER TABLE history_route_points ADD COLUMN elapsedRealtimeMs INTEGER")
        }
    }
    internal val migration7To8 = object : Migration(7, 8) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE history_route_points ADD COLUMN speedMps REAL")
        }
    }
    internal val migration8To9 = object : Migration(8, 9) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE history_route_points ADD COLUMN accuracyMeters REAL")
        }
    }
    internal val migration9To10 = object : Migration(9, 10) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("""
                CREATE TABLE IF NOT EXISTS location_cells (
                    cellId TEXT NOT NULL PRIMARY KEY,
                    latitude REAL NOT NULL,
                    longitude REAL NOT NULL,
                    geocodeStatus TEXT NOT NULL,
                    geocodedAt INTEGER,
                    lastError TEXT,
                    failureCount INTEGER NOT NULL
                )
            """.trimIndent())
            db.execSQL("""
                CREATE TABLE IF NOT EXISTS location_aliases (
                    aliasId TEXT NOT NULL PRIMARY KEY,
                    displayText TEXT NOT NULL,
                    normalizedText TEXT NOT NULL,
                    aliasType TEXT NOT NULL,
                    source TEXT NOT NULL
                )
            """.trimIndent())
            db.execSQL("CREATE INDEX IF NOT EXISTS index_location_aliases_normalizedText ON location_aliases(normalizedText)")
            db.execSQL("CREATE INDEX IF NOT EXISTS index_location_aliases_displayText ON location_aliases(displayText)")
            db.execSQL("""
                CREATE TABLE IF NOT EXISTS location_cell_aliases (
                    cellId TEXT NOT NULL,
                    aliasId TEXT NOT NULL,
                    rank INTEGER NOT NULL,
                    source TEXT NOT NULL,
                    PRIMARY KEY(cellId, aliasId),
                    FOREIGN KEY(cellId) REFERENCES location_cells(cellId) ON UPDATE NO ACTION ON DELETE CASCADE,
                    FOREIGN KEY(aliasId) REFERENCES location_aliases(aliasId) ON UPDATE NO ACTION ON DELETE CASCADE
                )
            """.trimIndent())
            db.execSQL("CREATE INDEX IF NOT EXISTS index_location_cell_aliases_cellId ON location_cell_aliases(cellId)")
            db.execSQL("CREATE INDEX IF NOT EXISTS index_location_cell_aliases_aliasId ON location_cell_aliases(aliasId)")
            db.execSQL("""
                CREATE TABLE IF NOT EXISTS history_location_cells (
                    historyId TEXT NOT NULL,
                    cellId TEXT NOT NULL,
                    role TEXT NOT NULL,
                    sequence INTEGER NOT NULL,
                    distanceMeters REAL NOT NULL,
                    PRIMARY KEY(historyId, cellId, role),
                    FOREIGN KEY(historyId) REFERENCES history_records(id) ON UPDATE NO ACTION ON DELETE CASCADE,
                    FOREIGN KEY(cellId) REFERENCES location_cells(cellId) ON UPDATE NO ACTION ON DELETE CASCADE
                )
            """.trimIndent())
            db.execSQL("CREATE INDEX IF NOT EXISTS index_history_location_cells_historyId ON history_location_cells(historyId)")
            db.execSQL("CREATE INDEX IF NOT EXISTS index_history_location_cells_cellId ON history_location_cells(cellId)")
            db.execSQL("CREATE INDEX IF NOT EXISTS index_history_location_cells_role_historyId ON history_location_cells(role,historyId)")
        }
    }
    internal val migration10To11 = object : Migration(10, 11) {
        override fun migrate(db: SupportSQLiteDatabase) {
            // v10 used INSERT OR REPLACE for shared aliases. SQLite implements REPLACE as a
            // delete+insert, so the delete could cascade away links from previously geocoded
            // cells. Requeue the derived cache; History and route source data remain untouched.
            db.execSQL("DELETE FROM location_cell_aliases")
            db.execSQL("DELETE FROM location_aliases")
            db.execSQL("UPDATE location_cells SET geocodeStatus='PENDING', geocodedAt=NULL, lastError=NULL, failureCount=0")
        }
    }
    internal val migration11To12 = object : Migration(11, 12) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("""
                CREATE TABLE IF NOT EXISTS memory_topic_assignments (
                    claimId TEXT NOT NULL,
                    l1Key TEXT NOT NULL,
                    l1Label TEXT NOT NULL,
                    l2Key TEXT NOT NULL,
                    l2Label TEXT NOT NULL,
                    createdAt INTEGER NOT NULL,
                    PRIMARY KEY(claimId, l1Key, l2Key),
                    FOREIGN KEY(claimId) REFERENCES atomic_claims(id) ON UPDATE NO ACTION ON DELETE CASCADE
                )
            """.trimIndent())
            db.execSQL("CREATE INDEX IF NOT EXISTS index_memory_topic_assignments_claimId ON memory_topic_assignments(claimId)")
            db.execSQL("CREATE INDEX IF NOT EXISTS index_memory_topic_assignments_l1Key_l2Key ON memory_topic_assignments(l1Key,l2Key)")
        }
    }
    internal val migration12To13 = object : Migration(12, 13) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE atomic_claims ADD COLUMN profile_type TEXT NOT NULL DEFAULT 'none'")
        }
    }
    internal val migration13To14 = object : Migration(13, 14) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("""
                CREATE TABLE IF NOT EXISTS history_sub_routes (
                    historyId TEXT NOT NULL, position INTEGER NOT NULL,
                    speedRegime TEXT NOT NULL, startPosition REAL NOT NULL, endPosition REAL NOT NULL,
                    startEpochMs INTEGER NOT NULL, endEpochMs INTEGER NOT NULL,
                    windowCount INTEGER NOT NULL, sparseWindowCount INTEGER NOT NULL,
                    classificationSource TEXT NOT NULL,
                    PRIMARY KEY(historyId, position),
                    FOREIGN KEY(historyId) REFERENCES history_records(id) ON UPDATE NO ACTION ON DELETE CASCADE
                )
            """.trimIndent())
            db.execSQL("CREATE INDEX IF NOT EXISTS index_history_sub_routes_historyId ON history_sub_routes(historyId)")
        }
    }
    internal val migration14To15 = object : Migration(14, 15) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("""CREATE TABLE IF NOT EXISTS message_entity_links (
                messageId TEXT NOT NULL, entityType TEXT NOT NULL, entityKey TEXT NOT NULL,
                label TEXT NOT NULL, historyId TEXT, evidence TEXT NOT NULL, confidence REAL NOT NULL,
                PRIMARY KEY(messageId, entityType, entityKey),
                FOREIGN KEY(messageId) REFERENCES chat_messages(id) ON UPDATE NO ACTION ON DELETE CASCADE
            )""".trimIndent())
            db.execSQL("CREATE INDEX IF NOT EXISTS index_message_entity_links_messageId ON message_entity_links(messageId)")
            db.execSQL("CREATE INDEX IF NOT EXISTS index_message_entity_links_entityType_entityKey ON message_entity_links(entityType, entityKey)")
            db.execSQL("""CREATE TABLE IF NOT EXISTS claim_entity_links (
                claimId TEXT NOT NULL, entityType TEXT NOT NULL, entityKey TEXT NOT NULL,
                label TEXT NOT NULL, historyId TEXT, evidence TEXT NOT NULL, confidence REAL NOT NULL,
                PRIMARY KEY(claimId, entityType, entityKey),
                FOREIGN KEY(claimId) REFERENCES atomic_claims(id) ON UPDATE NO ACTION ON DELETE CASCADE
            )""".trimIndent())
            db.execSQL("CREATE INDEX IF NOT EXISTS index_claim_entity_links_claimId ON claim_entity_links(claimId)")
            db.execSQL("CREATE INDEX IF NOT EXISTS index_claim_entity_links_entityType_entityKey ON claim_entity_links(entityType, entityKey)")
        }
    }
    internal val migration15To16 = object : Migration(15, 16) {
        override fun migrate(db: SupportSQLiteDatabase) {
            listOf("weather", "location", "media", "route", "walk").forEach { field ->
                val table = "conversation_${field}_records"
                db.execSQL("""CREATE TABLE IF NOT EXISTS $table (
                    id TEXT NOT NULL PRIMARY KEY,
                    sourceMessageId TEXT NOT NULL,
                    sourceMessageCreatedAt INTEGER NOT NULL,
                    historyId TEXT,
                    entityKey TEXT,
                    entityLabel TEXT,
                    expression TEXT NOT NULL,
                    fieldValue TEXT NOT NULL,
                    sourceEvidence TEXT NOT NULL,
                    topic TEXT NOT NULL,
                    sentiment TEXT,
                    createdAt INTEGER NOT NULL
                )""".trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS index_${table}_sourceMessageId ON $table(sourceMessageId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_${table}_historyId ON $table(historyId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_${table}_entityKey ON $table(entityKey)")
            }
        }
    }
    internal val migration16To17 = object : Migration(16, 17) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("CREATE TABLE IF NOT EXISTS recommendation_events (messageId TEXT NOT NULL PRIMARY KEY, payload TEXT NOT NULL, FOREIGN KEY(messageId) REFERENCES chat_messages(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
        }
    }
    internal val migration17To18 = object : Migration(17, 18) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("""CREATE TABLE IF NOT EXISTS profile_entries (
                id TEXT NOT NULL PRIMARY KEY,
                l1Key TEXT NOT NULL, l1Label TEXT NOT NULL,
                l2Key TEXT NOT NULL, l2Label TEXT NOT NULL,
                type TEXT NOT NULL, subject TEXT NOT NULL, statement TEXT NOT NULL,
                status TEXT NOT NULL, sourceClaimIds TEXT NOT NULL,
                latestSourceMessageAt INTEGER, cleanedAt INTEGER NOT NULL
            )""".trimIndent())
            db.execSQL("CREATE INDEX IF NOT EXISTS index_profile_entries_l1Key_l2Key ON profile_entries(l1Key,l2Key)")
            db.execSQL("CREATE INDEX IF NOT EXISTS index_profile_entries_type_status ON profile_entries(type,status)")
        }
    }
    internal val migration18To19 = object : Migration(18, 19) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("""CREATE TABLE IF NOT EXISTS route_utterances (
                sourceMessageId TEXT NOT NULL PRIMARY KEY, text TEXT NOT NULL, spokenAt INTEGER NOT NULL
            )""".trimIndent())
            db.execSQL("""CREATE TABLE IF NOT EXISTS route_utterance_targets (
                sourceMessageId TEXT NOT NULL, historyId TEXT NOT NULL,
                evidence TEXT NOT NULL, confidence REAL NOT NULL,
                PRIMARY KEY(sourceMessageId, historyId),
                FOREIGN KEY(sourceMessageId) REFERENCES route_utterances(sourceMessageId) ON UPDATE NO ACTION ON DELETE CASCADE,
                FOREIGN KEY(historyId) REFERENCES history_records(id) ON UPDATE NO ACTION ON DELETE CASCADE
            )""".trimIndent())
            db.execSQL("CREATE INDEX index_route_utterance_targets_sourceMessageId ON route_utterance_targets(sourceMessageId)")
            db.execSQL("CREATE INDEX index_route_utterance_targets_historyId ON route_utterance_targets(historyId)")
            // Existing extracted records already identify the relevant fields. Reuse them without
            // another model call; only surviving original user messages can supply exact raw text.
            val relevantClaims = """historyFields LIKE '%"LOCATION"%' OR
                historyFields LIKE '%"WALK"%' OR historyFields LIKE '%"ROUTE"%'""".trimIndent()
            val sources = """
                SELECT messageId AS sourceMessageId, historyId, evidence, confidence
                FROM message_entity_links WHERE entityType='ROUTE'
                UNION ALL SELECT sourceMessageId, historyId, reason AS evidence, 0.8 AS confidence
                FROM atomic_claims WHERE $relevantClaims
                UNION ALL SELECT sourceMessageId, historyId, sourceEvidence AS evidence, 0.8 AS confidence
                FROM conversation_location_records
                UNION ALL SELECT sourceMessageId, historyId, sourceEvidence AS evidence, 0.8 AS confidence
                FROM conversation_walk_records
                UNION ALL SELECT sourceMessageId, historyId, sourceEvidence AS evidence, 0.8 AS confidence
                FROM conversation_route_records
            """.trimIndent()
            db.execSQL("""INSERT OR IGNORE INTO route_utterances
                SELECT DISTINCT m.id, m.text, m.createdAt FROM chat_messages m
                JOIN ($sources) s ON s.sourceMessageId=m.id WHERE m.role='user'
            """.trimIndent())
            db.execSQL("""INSERT OR IGNORE INTO route_utterance_targets
                SELECT s.sourceMessageId, s.historyId, s.evidence, s.confidence FROM ($sources) s
                JOIN route_utterances u ON u.sourceMessageId=s.sourceMessageId
                JOIN history_records h ON h.id=s.historyId
                WHERE h.isWalkRecord=1
                    AND (SELECT count(*) FROM history_route_points p WHERE p.historyId=h.id) >= 2
            """.trimIndent())
        }
    }
    internal val migration19To20 = object : Migration(19, 20) {
        override fun migrate(db: SupportSQLiteDatabase) =
            com.example.chatagent.platform.database.migration.ConversationStatementMigration.migrate(db)
    }
    internal val migration20To21 = object : Migration(20, 21) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE history_records ADD COLUMN routeMemosJson TEXT")
        }
    }
    internal val migration21To22 = object : Migration(21, 22) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("""CREATE TABLE IF NOT EXISTS memory_topic_aliases (
                l1Key TEXT NOT NULL, aliasKey TEXT NOT NULL, canonicalKey TEXT NOT NULL,
                canonicalLabel TEXT NOT NULL, updatedAt INTEGER NOT NULL,
                PRIMARY KEY(l1Key, aliasKey))""".trimIndent())
            db.execSQL("CREATE INDEX IF NOT EXISTS index_memory_topic_aliases_l1Key_canonicalKey ON memory_topic_aliases(l1Key, canonicalKey)")
            db.execSQL("""CREATE TABLE IF NOT EXISTS memory_claim_relations (
                l1Key TEXT NOT NULL, l2Key TEXT NOT NULL, sourceClaimId TEXT NOT NULL,
                targetClaimId TEXT NOT NULL, relationType TEXT NOT NULL, createdAt INTEGER NOT NULL,
                PRIMARY KEY(l1Key, l2Key, sourceClaimId, targetClaimId, relationType),
                FOREIGN KEY(sourceClaimId) REFERENCES atomic_claims(id) ON UPDATE NO ACTION ON DELETE CASCADE,
                FOREIGN KEY(targetClaimId) REFERENCES atomic_claims(id) ON UPDATE NO ACTION ON DELETE CASCADE)""".trimIndent())
            db.execSQL("CREATE INDEX IF NOT EXISTS index_memory_claim_relations_sourceClaimId ON memory_claim_relations(sourceClaimId)")
            db.execSQL("CREATE INDEX IF NOT EXISTS index_memory_claim_relations_targetClaimId ON memory_claim_relations(targetClaimId)")
            db.execSQL("CREATE INDEX IF NOT EXISTS index_memory_claim_relations_l1Key_l2Key ON memory_claim_relations(l1Key, l2Key)")
        }
    }
    internal val migration25To26 = object : Migration(25, 26) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE history_records ADD COLUMN linkedPhotoUrisJson TEXT")
        }
    }
    internal val migration24To25 = object : Migration(24, 25) {
        override fun migrate(db: SupportSQLiteDatabase) {
            // 과거 기록의 곡별 횟수로 청취 순서를 추정하지 않는다.
            db.execSQL("ALTER TABLE history_playlist_entries ADD COLUMN walkPlayPositions TEXT")
        }
    }
    internal val migration23To24 = object : Migration(23, 24) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE chat_messages ADD COLUMN photoUri TEXT")
        }
    }
    internal val migration22To23 = object : Migration(22, 23) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("""CREATE TABLE IF NOT EXISTS memory_graph_states (
                l1Key TEXT NOT NULL, l2Key TEXT NOT NULL, inputFingerprint TEXT NOT NULL,
                cleanedAt INTEGER NOT NULL, PRIMARY KEY(l1Key, l2Key))""".trimIndent())
        }
    }
    internal fun openStandalone(context: Context, name: String): AppDatabase =
        Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, name)
            .addMigrations(migration1To2, migration2To3, migration3To4, migration4To5, migration5To6, migration6To7, migration7To8, migration8To9, migration9To10, migration10To11, migration11To12, migration12To13, migration13To14, migration14To15, migration15To16, migration16To17, migration17To18, migration18To19, migration19To20, migration20To21, migration21To22, migration22To23, migration23To24, migration24To25, migration25To26)
            .setJournalMode(androidx.room.RoomDatabase.JournalMode.TRUNCATE)
            .build()

    @Volatile var startupFailure: Throwable? = null
        internal set

    @Volatile private var instance: AppDatabase? = null
    private val lock = Any()
    @JvmStatic fun get(context: Context): AppDatabase {
        startupFailure?.let { throw IllegalStateException("데이터 복원을 완료하지 못했습니다. 다시 실행해 주세요.", it) }
        instance?.let { return it }
        return DatabaseIo.run {
            synchronized(lock) {
                instance ?: Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, "app.db")
                    .addMigrations(migration1To2, migration2To3, migration3To4, migration4To5, migration5To6, migration6To7, migration7To8, migration8To9, migration9To10, migration10To11, migration11To12, migration12To13, migration13To14, migration14To15, migration15To16, migration16To17, migration17To18, migration18To19, migration19To20, migration20To21, migration21To22, migration22To23, migration23To24, migration24To25, migration25To26)
                    .build().let { db ->
                        try {
                            LegacyDatabaseImporter(context.applicationContext, db).migrate()
                            instance = db
                            db
                        } catch (error: Throwable) { db.close(); throw error }
                    }
            }
        }
    }
}
